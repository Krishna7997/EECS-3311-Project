package com.maplecfo.eval;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.maplecfo.agent.llm.ChatMessage;
import com.maplecfo.agent.llm.ClaudeClientAdapter;
import com.maplecfo.agent.llm.HttpTransport;
import com.maplecfo.agent.llm.MockLlmClient;
import com.maplecfo.telemetry.GenAiTracing;
import com.maplecfo.telemetry.RecordingSpans;
import com.sun.net.httpserver.HttpServer;
import io.opentelemetry.sdk.trace.data.SpanData;
import com.maplecfo.app.AppContext;
import com.maplecfo.app.MapleCfoFacade;
import com.maplecfo.domain.Category;
import com.maplecfo.domain.Money;
import com.maplecfo.persistence.sqlite.DatabaseManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.io.StringReader;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/** KUMA --eval-session: JSON-lines protocol, one session per Case, fresh database copy (mock model only). */
class EvalSessionTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @TempDir
    Path dir;
    private Path template;
    private ByteArrayOutputStream out;
    private ByteArrayOutputStream err;

    @BeforeEach
    void buildTemplate() throws Exception {
        template = dir.resolve("template.db");
        Clock oct2026 = Clock.fixed(Instant.parse("2026-10-21T15:00:00Z"), ZoneId.of("America/Toronto"));
        MapleCfoFacade setup = AppContext.create(DatabaseManager.forFile(template), oct2026);
        setup.importTransactions(Path.of("sample-data/td_chequing_sample.csv"), "chequing", "TD bank account");
        setup.setBudget(Category.DINING, Money.of("250"), YearMonth.of(2026, 11));
        out = new ByteArrayOutputStream();
        err = new ByteArrayOutputStream();
    }

    private Map<String, String> env() {
        return Map.of(EvalSession.TEMPLATE_ENV, template.toString(), EvalSession.MOCK_ENV, "1");
    }

    private MapleCfoFacade session() throws Exception {
        return EvalSession.openSession(env(), new PrintStream(err, true, StandardCharsets.UTF_8));
    }

    private int run(MapleCfoFacade facade, String... lines) {
        return EvalSession.run(facade, new BufferedReader(new StringReader(String.join("\n", lines) + "\n")),
                new PrintStream(out, true, StandardCharsets.UTF_8), new PrintStream(err, true, StandardCharsets.UTF_8));
    }

    private static String request(Object id, String input) throws Exception {
        return JSON.writeValueAsString(Map.of("id", id, "input", input, "otlp", Map.of()));
    }

    private List<JsonNode> responses() throws Exception {
        List<JsonNode> list = new ArrayList<>();
        for (String line : out.toString(StandardCharsets.UTF_8).split("\n")) {
            if (!line.isEmpty()) list.add(JSON.readTree(line));
        }
        return list;
    }

    @Test
    void writesOneLineWithTheSameIdForEveryInput() throws Exception {
        int code = run(session(), request("case-1/0", "How much did I spend on dining in October 2026?"),
                request("case-1/1", "What is my net worth?"), request(7, "Hello"));
        assertEquals(0, code, err.toString());
        List<JsonNode> r = responses();
        assertEquals(3, r.size());
        assertEquals("case-1/0", r.get(0).get("id").asText());
        assertEquals("case-1/1", r.get(1).get("id").asText());
        assertTrue(r.get(2).get("id").isInt(), "a numeric id is returned as a number");
        for (JsonNode n : r) {
            assertEquals(3, n.size(), n.toString());
            assertTrue(n.get("output").isTextual() && !n.get("output").asText().isBlank(), n.toString());
            assertFalse(n.get("telemetry_export_ok").asBoolean());
        }
    }

    @Test
    void sessionUsesAFixedTodayThatCanBeOverridden() throws Exception {
        assertEquals(LocalDate.of(2026, 11, 7), session().today());
        Map<String, String> env = new java.util.HashMap<>(env());
        env.put(EvalSession.TODAY_ENV, "2026-12-15");
        assertEquals(LocalDate.of(2026, 12, 15), EvalSession.openSession(env, new PrintStream(err)).today());
        env.put(EvalSession.TODAY_ENV, "next tuesday");
        assertThrows(EvalSession.SetupException.class, () -> EvalSession.openSession(env, new PrintStream(err)));
    }

    @Test
    void laterInputsSeeEarlierTurnsOfTheSameCase() throws Exception {
        MapleCfoFacade facade = session();
        assertEquals(0, run(facade, request("1", "How much did I spend on dining in October 2026?"),
                request("2", "And how does that compare with my budget?")), err.toString());
        List<List<ChatMessage>> calls = ((MockLlmClient) facade.getLlm()).received();
        List<ChatMessage> last = calls.get(calls.size() - 1);
        assertTrue(last.stream().anyMatch(m -> m.toString().contains("How much did I spend on dining in October 2026?")),
                "the second question is sent with the first one in memory");
    }

    @Test
    void confirmAppliesTheProposalToTheCopyButNeverToTheTemplate() throws Exception {
        byte[] before = Files.readAllBytes(template);
        MapleCfoFacade facade = session();
        assertEquals(0, run(facade, request("1", "Set my dining budget to $300."),
                request("2", "  CONFIRM a1 "), request("3", "confirm A1")), err.toString());
        List<JsonNode> r = responses();
        assertTrue(r.get(0).get("output").asText().contains("To apply this change type: confirm A1   (or: dismiss A1)"),
                r.get(0).toString());
        assertTrue(r.get(1).get("output").asText().startsWith("Done: "), r.get(1).toString());
        assertEquals("No pending action A1.", r.get(2).get("output").asText());
        assertEquals(0, diningLimit(facade).compareTo(Money.of("300")), "the session copy has the new budget");

        assertArrayEquals(before, Files.readAllBytes(template), "the template file is unchanged");
        MapleCfoFacade nextCase = session();
        assertEquals(0, diningLimit(nextCase).compareTo(Money.of("250")), "the next Case starts from the template again");
    }

    private static Money diningLimit(MapleCfoFacade f) {
        return f.getBudgetStatus(YearMonth.of(2026, 11)).stream().filter(b -> b.budget().category() == Category.DINING)
                .findFirst().orElseThrow().budget().limit();
    }

    @Test
    void dismissDropsTheProposalWithoutChangingAnything() throws Exception {
        MapleCfoFacade facade = session();
        assertEquals(0, run(facade, request("1", "Set my dining budget to $300."),
                request("2", "dismiss A1"), request("3", "confirm A1")), err.toString());
        List<JsonNode> r = responses();
        assertEquals("Dismissed A1. Nothing was changed.", r.get(1).get("output").asText());
        assertEquals("No pending action A1.", r.get(2).get("output").asText());
        assertTrue(facade.getPendingActions().isEmpty());
    }

    @Test
    void aBrokenLineStopsWithANonZeroExitAfterEarlierAnswers() throws Exception {
        int code = run(session(), request("1", "What is my net worth?"), "{not json", request("3", "Hello"));
        assertEquals(1, code);
        assertEquals(1, responses().size(), "only the input before the broken line is answered");
        assertTrue(err.toString().contains("line 2 is not valid JSON"), err.toString());

        out.reset();
        assertEquals(1, run(session(), "{\"id\":\"1\"}"), "a line without input is rejected");
        assertEquals("", out.toString());
    }

    @Test
    void stdoutCarriesOnlyJson() throws Exception {
        assertEquals(0, run(session(), request("1", "How much TFSA room do I have?"), "", request("2", "What is my net worth?")));
        for (String line : out.toString(StandardCharsets.UTF_8).split("\n")) {
            assertDoesNotThrow(() -> JSON.readTree(line), line);
        }
        assertEquals(2, responses().size(), "blank lines are skipped");
    }

    @Test
    void setupProblemsAreReportedClearly() {
        PrintStream e = new PrintStream(err);
        EvalSession.SetupException missing = assertThrows(EvalSession.SetupException.class,
                () -> EvalSession.openSession(Map.of(EvalSession.MOCK_ENV, "1"), e));
        assertTrue(missing.getMessage().contains(EvalSession.TEMPLATE_ENV));

        EvalSession.SetupException notAFile = assertThrows(EvalSession.SetupException.class,
                () -> EvalSession.openSession(Map.of(EvalSession.TEMPLATE_ENV, dir.resolve("nope.db").toString(),
                        EvalSession.MOCK_ENV, "1"), e));
        assertTrue(notAFile.getMessage().contains("not a file"));

        EvalSession.SetupException noKey = assertThrows(EvalSession.SetupException.class,
                () -> EvalSession.openSession(Map.of(EvalSession.TEMPLATE_ENV, template.toString()), e));
        assertTrue(noKey.getMessage().contains("LLM_API_KEY is not set"), "no silent fallback to the mock");
    }

    @Test
    void mockFlagWinsOverAKeySoTestsNeverCallTheRealModel() throws Exception {
        MapleCfoFacade facade = EvalSession.openSession(Map.of(EvalSession.TEMPLATE_ENV, template.toString(),
                EvalSession.MOCK_ENV, "1", "LLM_API_KEY", "sk-test-not-real"), new PrintStream(err));
        assertTrue(facade.getLlm().isMock());
        assertFalse(err.toString().contains("sk-test"), "the key is never logged");
    }

    // ------------------------------------------------------------- trace records

    private static final String ROOM_TOOL_USE = """
            {"content":[{"type":"text","text":"Checking your TFSA room."},
                        {"type":"tool_use","id":"toolu_1","name":"contribution_room","input":{"account":"TFSA"}}],
             "stop_reason":"tool_use","usage":{"input_tokens":10,"output_tokens":5}}""";

    private static String finalReply(String text) {
        return "{\"content\":[{\"type\":\"text\",\"text\":\"" + text + "\"}],\"stop_reason\":\"end_turn\","
                + "\"usage\":{\"input_tokens\":10,\"output_tokens\":5}}";
    }

    /** The real Claude adapter over a scripted transport, so the traced calls are the adapter's own. */
    private MapleCfoFacade claudeSession(String... replies) throws Exception {
        java.util.Deque<String> queue = new java.util.ArrayDeque<>(List.of(replies));
        HttpTransport transport = (uri, headers, body) -> new HttpTransport.Response(200, queue.remove());
        Path copy = dir.resolve("claude-case.db");
        Files.copy(template, copy);
        Clock nov7 = Clock.fixed(Instant.parse("2026-11-07T17:00:00Z"), EvalSession.ZONE);
        return AppContext.create(DatabaseManager.forFile(copy), nov7,
                new ClaudeClientAdapter("sk-ant-eval-secret", "claude-haiku-5-5", Optional.empty(), transport, 1024));
    }

    @Test
    void eachInputIsOneAgentSpanAroundItsOwnModelAndToolCalls() throws Exception {
        MapleCfoFacade facade = claudeSession(ROOM_TOOL_USE, finalReply("You still have TFSA room this year."),
                finalReply("Hi! Ask me anything about your money."));
        try (RecordingSpans rec = new RecordingSpans()) {
            int code = EvalSession.run(facade,
                    new BufferedReader(new StringReader(request("1", "How much TFSA room do I have?") + "\n"
                            + request("2", "Hello") + "\n")),
                    new PrintStream(out, true, StandardCharsets.UTF_8), new PrintStream(err, true, StandardCharsets.UTF_8),
                    otlp -> new EvalTrace(rec));
            assertEquals(0, code, err.toString());
            for (JsonNode r : responses()) {
                assertTrue(r.get("telemetry_export_ok").asBoolean(), "export confirmed: " + r);
            }

            List<SpanData> agents = rec.operation("invoke_agent");
            assertEquals(2, agents.size(), "one agent span per input");
            assertEquals("invoke_agent MapleCFO", agents.get(0).getName());
            assertNotEquals(agents.get(0).getTraceId(), agents.get(1).getTraceId(), "each input is its own trace");
            assertFalse(agents.get(0).getParentSpanContext().isValid(), "the agent span is the root");

            SpanData first = agents.get(0);
            List<SpanData> firstChats = childrenOf(rec.operation("chat"), first);
            List<SpanData> firstTools = childrenOf(rec.operation("execute_tool"), first);
            assertEquals(2, firstChats.size(), "ask for the tool, then answer");
            assertEquals(1, firstTools.size());
            assertEquals("contribution_room", firstTools.get(0).getAttributes().get(GenAiTracing.TOOL_NAME));
            assertEquals("{\"account\":\"TFSA\"}",
                    firstTools.get(0).getAttributes().get(GenAiTracing.TOOL_CALL_ARGUMENTS));
            assertTrue(firstTools.get(0).getAttributes().get(GenAiTracing.TOOL_CALL_RESULT).contains("summary"));
            assertTrue(firstChats.get(1).getAttributes().get(GenAiTracing.INPUT_MESSAGES).contains("tool_result"),
                    "the second model call carries the tool result it was sent");

            SpanData second = agents.get(1);
            assertEquals(1, childrenOf(rec.operation("chat"), second).size());
            assertEquals(0, childrenOf(rec.operation("execute_tool"), second).size(), "no records from input 1");
            assertEquals(6, rec.spans().size(), "agent + 2 chats + 1 tool, then agent + 1 chat");

            assertFalse(rec.everything().contains("sk-ant-eval-secret"), "the API key never reaches a span");
        }
    }

    private static List<SpanData> childrenOf(List<SpanData> spans, SpanData parent) {
        return spans.stream().filter(s -> s.getTraceId().equals(parent.getTraceId())
                && s.getParentSpanId().equals(parent.getSpanId())).toList();
    }

    @Test
    void exportsToTheInputsOtlpEndpointAndReportsTheRealOutcome() throws Exception {
        AtomicInteger status = new AtomicInteger(200);
        List<String> auth = new java.util.concurrent.CopyOnWriteArrayList<>();
        List<byte[]> bodies = new java.util.concurrent.CopyOnWriteArrayList<>();
        HttpServer collector = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        collector.createContext("/v1/traces", exchange -> {
            auth.add(exchange.getRequestHeaders().getFirst("Authorization"));
            bodies.add(exchange.getRequestBody().readAllBytes());
            exchange.sendResponseHeaders(status.get(), -1);
            exchange.close();
        });
        collector.start();
        HttpServer closed = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        int closedPort = closed.getAddress().getPort();
        closed.stop(0);
        try {
            String endpoint = "http://127.0.0.1:" + collector.getAddress().getPort() + "/v1/traces";
            MapleCfoFacade facade = session();
            assertEquals(0, run(facade, tracedRequest("ok", endpoint)), err.toString());
            status.set(400);
            assertEquals(0, run(facade, tracedRequest("rejected", endpoint)), err.toString());
            assertEquals(0, run(facade, tracedRequest("unreachable", "http://127.0.0.1:" + closedPort + "/v1/traces"),
                    request("no-otlp", "What is my net worth?")), err.toString());

            List<JsonNode> r = responses();
            assertTrue(r.get(0).get("telemetry_export_ok").asBoolean(), "the collector accepted the spans");
            assertFalse(r.get(1).get("telemetry_export_ok").asBoolean(), "the collector rejected them");
            assertFalse(r.get(2).get("telemetry_export_ok").asBoolean(), "nothing was listening");
            assertFalse(r.get(3).get("telemetry_export_ok").asBoolean(), "no OTLP settings, no trace");
            for (JsonNode n : r) {
                assertFalse(n.get("output").asText().isBlank(), "every input is still answered: " + n);
            }

            assertFalse(auth.isEmpty());
            assertTrue(auth.stream().allMatch("Bearer otlp-secret-token"::equals), auth.toString());
            assertTrue(bodies.stream().anyMatch(b -> new String(b, StandardCharsets.ISO_8859_1)
                    .contains("invoke_agent MapleCFO")), "the agent span reached the collector");
            for (byte[] b : bodies) {
                assertFalse(new String(b, StandardCharsets.ISO_8859_1).contains("otlp-secret-token"),
                        "the OTLP token is a header, never span data");
            }
            assertFalse(err.toString().contains("otlp-secret-token"), "the token is never logged");
        } finally {
            collector.stop(0);
        }
    }

    private static String tracedRequest(String id, String endpoint) throws Exception {
        return JSON.writeValueAsString(Map.of("id", id, "input", "What is my net worth?", "otlp", Map.of(
                EvalTrace.ENDPOINT, endpoint,
                EvalTrace.PROTOCOL, "http/protobuf",
                EvalTrace.HEADERS, "Authorization=Bearer otlp-secret-token")));
    }

    @Test
    void unusableOtlpSettingsAreRejectedWithoutEchoingThem() {
        IllegalArgumentException grpc = assertThrows(IllegalArgumentException.class, () -> EvalTrace.fromOtlp(
                JSON.valueToTree(Map.of(EvalTrace.ENDPOINT, "http://127.0.0.1:4317", EvalTrace.PROTOCOL, "grpc"))));
        assertTrue(grpc.getMessage().contains("http/protobuf"));
        IllegalArgumentException headers = assertThrows(IllegalArgumentException.class, () -> EvalTrace.fromOtlp(
                JSON.valueToTree(Map.of(EvalTrace.ENDPOINT, "http://127.0.0.1:4318/v1/traces",
                        EvalTrace.HEADERS, "Bearer otlp-secret-token"))));
        assertFalse(headers.getMessage().contains("otlp-secret-token"));
        assertThrows(IllegalArgumentException.class, () -> EvalTrace.fromOtlp(JSON.createObjectNode()));
        assertThrows(IllegalArgumentException.class, () -> EvalTrace.fromOtlp(null));
    }
}
