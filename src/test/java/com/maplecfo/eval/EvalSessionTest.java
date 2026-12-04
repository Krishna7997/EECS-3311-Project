package com.maplecfo.eval;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.maplecfo.agent.llm.ChatMessage;
import com.maplecfo.agent.llm.MockLlmClient;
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
}
