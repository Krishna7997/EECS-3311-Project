package com.maplecfo.eval;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.maplecfo.agent.AgentResponse;
import com.maplecfo.app.AppConfig;
import com.maplecfo.app.AppContext;
import com.maplecfo.app.MapleCfoFacade;
import com.maplecfo.persistence.sqlite.DatabaseManager;
import com.maplecfo.telemetry.GenAiTracing;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Scope;

import java.io.BufferedReader;
import java.io.FileOutputStream;
import java.io.FileDescriptor;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * KUMA evaluation entry point: {@code java -jar maplecfo.jar --eval-session}.
 *
 * <p>One process is one Case. It reads one JSON object per line from standard input,
 * {@code {"id": ..., "input": "...", "otlp": {...}}}, and writes exactly one JSON line per input,
 * {@code {"id": same id, "output": "...", "telemetry_export_ok": true|false}}. Standard output carries only
 * these lines; every log and error goes to standard error.
 *
 * <p>Each input is traced to the OTLP endpoint in its own {@code "otlp"} object ({@link EvalTrace}): one
 * {@code invoke_agent} span, with a {@code chat} span for every request to Claude and an {@code execute_tool}
 * span for every tool run inside it. The spans are flushed before the reply, and {@code telemetry_export_ok}
 * is true only when the export was confirmed. Without usable OTLP settings the input is still answered, untraced.
 *
 * <p>All inputs of a Case share one {@link MapleCfoFacade}, so conversation memory and pending proposals
 * last for the whole Case. Each Case starts from a fresh copy of the demo database
 * ({@code MAPLECFO_EVAL_DB_TEMPLATE}), so a confirmed change never reaches the next Case.
 *
 * <p>Exit codes: 0 at end of input, 1 for a broken input line or an agent failure, 2 for a setup problem
 * (missing template, bad date, missing API key).
 */
public final class EvalSession {

    public static final String TEMPLATE_ENV = "MAPLECFO_EVAL_DB_TEMPLATE";
    public static final String TODAY_ENV = "MAPLECFO_TODAY";
    public static final String MOCK_ENV = "MAPLECFO_EVAL_MOCK";
    public static final LocalDate DEFAULT_TODAY = LocalDate.of(2026, 11, 7);
    public static final ZoneId ZONE = ZoneId.of("America/Toronto");
    static final String AGENT_NAME = "MapleCFO";

    static final int EXIT_OK = 0;
    static final int EXIT_FAILED = 1;
    static final int EXIT_SETUP = 2;

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern CONFIRM_OR_DISMISS =
            Pattern.compile("(confirm|dismiss)\\s+(\\S+)", Pattern.CASE_INSENSITIVE);

    private EvalSession() {
    }

    public static void main(String[] args) {
        // Keep the real stdout for protocol lines only; anything else that prints goes to stderr.
        PrintStream protocol = new PrintStream(new FileOutputStream(FileDescriptor.out), false, StandardCharsets.UTF_8);
        PrintStream err = System.err;
        System.setOut(err);
        int code;
        try {
            MapleCfoFacade facade = openSession(System.getenv(), err);
            BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
            code = run(facade, in, protocol, err);
        } catch (SetupException e) {
            err.println("eval-session: " + e.getMessage());
            code = EXIT_SETUP;
        }
        protocol.flush();
        err.flush();
        System.exit(code);
    }

    /** A setting the evaluation needs is missing or wrong; the session does not start. */
    static final class SetupException extends Exception {
        SetupException(String message) {
            super(message);
        }
    }

    /**
     * Builds the session's application from the environment: a private copy of the template database,
     * a fixed "today" and the real model (or the mock, only when {@code MAPLECFO_EVAL_MOCK=1}).
     */
    static MapleCfoFacade openSession(Map<String, String> env, PrintStream err) throws SetupException {
        Path template = templateDatabase(env);
        Clock clock = Clock.fixed(today(env).atTime(12, 0).atZone(ZONE).toInstant(), ZONE);
        AppConfig config = modelConfig(env);
        Path copy = copyTemplate(template);
        err.println("eval-session: database " + copy + ", today " + LocalDate.now(clock)
                + (config.apiKey().isPresent() ? ", model " + config.model() : ", MOCK model (tests only)"));
        return AppContext.create(DatabaseManager.forFile(copy), clock, config);
    }

    static Path templateDatabase(Map<String, String> env) throws SetupException {
        String value = env.get(TEMPLATE_ENV);
        if (value == null || value.isBlank()) {
            throw new SetupException(TEMPLATE_ENV + " is not set. Point it to the demo database built by "
                    + "sample-data/demo/build-eval-db.sh.");
        }
        Path template = Path.of(value.trim());
        if (!Files.isRegularFile(template)) {
            throw new SetupException(TEMPLATE_ENV + " points to " + template + ", which is not a file. Build it with "
                    + "sample-data/demo/build-eval-db.sh.");
        }
        return template;
    }

    static LocalDate today(Map<String, String> env) throws SetupException {
        String value = env.get(TODAY_ENV);
        if (value == null || value.isBlank()) {
            return DEFAULT_TODAY;
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException e) {
            throw new SetupException(TODAY_ENV + " must be an ISO date such as 2026-11-07, not '" + value + "'.");
        }
    }

    /** Settings from the environment only (no .env file), so the evaluation never picks up a local key by accident. */
    static AppConfig modelConfig(Map<String, String> env) throws SetupException {
        Map<String, String> settings = new HashMap<>();
        env.forEach((k, v) -> {
            if (k.startsWith("LLM_") || k.startsWith("MAPLECFO_")) settings.put(k, v);
        });
        AppConfig config = AppConfig.of(settings);
        if ("1".equals(env.get(MOCK_ENV))) {
            return config.with("LLM_API_KEY", "");
        }
        if (config.apiKey().isEmpty()) {
            throw new SetupException("LLM_API_KEY is not set, so there is no model to evaluate. Pass it with "
                    + "docker run -e LLM_API_KEY (" + MOCK_ENV + "=1 uses the offline mock, for tests only).");
        }
        return config;
    }

    /** Copies the template into a new temporary folder, so the template itself is never opened or changed. */
    static Path copyTemplate(Path template) throws SetupException {
        try {
            Path dir = Files.createTempDirectory("maplecfo-eval-");
            Path copy = dir.resolve("session.db");
            Files.copy(template, copy);
            copy.toFile().deleteOnExit();
            dir.resolve("limits_cache.json").toFile().deleteOnExit();
            dir.toFile().deleteOnExit();
            return copy;
        } catch (IOException e) {
            throw new SetupException("cannot copy " + template + " to a temporary folder: " + e.getMessage());
        }
    }

    /** The protocol loop: one JSON line out for every JSON line in, until end of input. */
    static int run(MapleCfoFacade facade, BufferedReader in, PrintStream out, PrintStream err) {
        return run(facade, in, out, err, EvalTrace::fromOtlp);
    }

    /** As above, with the per-input trace built by {@code traces} from the input's "otlp" object (tests). */
    static int run(MapleCfoFacade facade, BufferedReader in, PrintStream out, PrintStream err,
                   Function<JsonNode, EvalTrace> traces) {
        int lineNo = 0;
        try {
            String line;
            while ((line = in.readLine()) != null) {
                lineNo++;
                if (line.isBlank()) {
                    continue;
                }
                JsonNode request;
                try {
                    request = JSON.readTree(line);
                } catch (JsonProcessingException e) {
                    err.println("eval-session: line " + lineNo + " is not valid JSON: " + e.getOriginalMessage());
                    return EXIT_FAILED;
                }
                if (request == null || !request.isObject() || !request.hasNonNull("id")
                        || !request.path("input").isTextual()) {
                    err.println("eval-session: line " + lineNo + " needs an \"id\" and a text \"input\".");
                    return EXIT_FAILED;
                }
                String input = request.get("input").asText();
                String output;
                boolean exported = false;
                EvalTrace trace = openTrace(traces, request.get("otlp"), lineNo, err);
                try {
                    output = trace == null ? answer(facade, input) : answerTraced(facade, input, trace.tracer());
                    if (trace != null) {
                        exported = trace.delivered();
                        if (!exported) {
                            err.println("eval-session: line " + lineNo + ": the trace export was not confirmed.");
                        }
                    }
                } finally {
                    if (trace != null) {
                        trace.close();
                    }
                }
                ObjectNode response = JSON.createObjectNode();
                response.set("id", request.get("id"));
                response.put("output", output);
                response.put("telemetry_export_ok", exported);
                out.println(JSON.writeValueAsString(response));
                out.flush();
                if (out.checkError()) {
                    err.println("eval-session: standard output is closed.");
                    return EXIT_FAILED;
                }
            }
            return EXIT_OK;
        } catch (IOException | RuntimeException e) {
            err.println("eval-session: the agent failed on line " + lineNo + ": " + e);
            e.printStackTrace(err);
            return EXIT_FAILED;
        }
    }

    /** The input's trace, or null (logged) when its OTLP settings are missing or unusable. */
    private static EvalTrace openTrace(Function<JsonNode, EvalTrace> traces, JsonNode otlp, int lineNo,
                                       PrintStream err) {
        try {
            return traces.apply(otlp);
        } catch (RuntimeException e) {
            err.println("eval-session: line " + lineNo + " is answered without a trace: " + e.getMessage());
            return null;
        }
    }

    /**
     * {@link #answer} inside one {@code invoke_agent} span. The tracer is active for the call, so the model and
     * tool spans started by the agent become its children.
     */
    static String answerTraced(MapleCfoFacade facade, String input, Tracer tracer) {
        Span span = tracer.spanBuilder("invoke_agent " + AGENT_NAME)
                .setAttribute(GenAiTracing.OPERATION_NAME, "invoke_agent")
                .startSpan();
        try (Scope active = GenAiTracing.activate(tracer); Scope current = span.makeCurrent()) {
            String output = answer(facade, input);
            span.setStatus(StatusCode.OK);
            return output;
        } catch (RuntimeException e) {
            span.setStatus(StatusCode.ERROR, e.getClass().getSimpleName());
            throw e;
        } finally {
            span.end();
        }
    }

    /** "confirm A1" and "dismiss A1" act on a proposal, as in the CLI; anything else goes to the agent. */
    static String answer(MapleCfoFacade facade, String input) {
        Matcher m = CONFIRM_OR_DISMISS.matcher(input.trim());
        if (m.matches()) {
            String id = m.group(2);
            if (m.group(1).equalsIgnoreCase("confirm")) {
                try {
                    return "Done: " + facade.confirmProposedAction(id) + ".";
                } catch (NoSuchElementException e) {
                    return "No pending action " + id + ".";
                }
            }
            return facade.dismissProposedAction(id) ? "Dismissed " + id + ". Nothing was changed."
                    : "No pending action " + id + ".";
        }
        AgentResponse r = facade.askCfo(input);
        StringBuilder b = new StringBuilder(r.answer());
        for (String id : r.pendingActionIds()) {
            b.append("\n  To apply this change type: confirm ").append(id).append("   (or: dismiss ").append(id).append(")");
        }
        return b.toString();
    }
}
