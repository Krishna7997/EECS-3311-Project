package com.maplecfo.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.maplecfo.agent.llm.ToolCall;
import com.maplecfo.telemetry.GenAiTracing;
import com.maplecfo.telemetry.RecordingSpans;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.context.Scope;
import io.opentelemetry.sdk.trace.data.SpanData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** One execute_tool span per real tool run, with the actual arguments and result (KUMA evaluation traces). */
class ToolRegistryTracingTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    /** Doubles "x"; refuses a negative x; throws when x is 13. */
    private static final class DoubleTool implements FinanceTool {
        @Override public String name() { return "double_it"; }
        @Override public String description() { return "Doubles x"; }
        @Override public JsonNode schema() { return JSON.createObjectNode(); }

        @Override
        public ToolResult execute(String callId, JsonNode args) {
            int x = args.path("x").asInt();
            if (x == 13) throw new IllegalStateException("unlucky");
            if (x < 0) return ToolResult.error(callId, "x must not be negative");
            return ToolResult.ok(callId, JSON.createObjectNode().put("result", 2 * x));
        }
    }

    private final ToolRegistry registry = new ToolRegistry();
    private RecordingSpans rec;
    private Scope active;

    @BeforeEach
    void activate() {
        registry.register(new DoubleTool());
        rec = new RecordingSpans();
        active = GenAiTracing.activate(rec.tracer());
    }

    @AfterEach
    void close() {
        active.close();
        rec.close();
    }

    private static ToolCall call(String name, String args) throws Exception {
        return new ToolCall("toolu_1", name, JSON.readTree(args));
    }

    @Test
    void recordsArgumentsAndResultOfASuccessfulRun() throws Exception {
        ToolResult r = registry.execute(call("double_it", "{\"x\":21}"));
        assertTrue(r.success());
        SpanData span = rec.spans().get(0);
        assertEquals("execute_tool double_it", span.getName());
        assertEquals("execute_tool", span.getAttributes().get(GenAiTracing.OPERATION_NAME));
        assertEquals("double_it", span.getAttributes().get(GenAiTracing.TOOL_NAME));
        assertEquals("{\"x\":21}", span.getAttributes().get(GenAiTracing.TOOL_CALL_ARGUMENTS));
        assertEquals(r.toJson(), span.getAttributes().get(GenAiTracing.TOOL_CALL_RESULT));
        assertEquals(StatusCode.OK, span.getStatus().getStatusCode());
    }

    @Test
    void aFailedToolIsAnErrorWithTheErrorItReturned() throws Exception {
        ToolResult r = registry.execute(call("double_it", "{\"x\":-1}"));
        assertFalse(r.success());
        SpanData span = rec.spans().get(0);
        assertEquals(StatusCode.ERROR, span.getStatus().getStatusCode());
        assertEquals("x must not be negative", span.getStatus().getDescription());
        assertEquals(r.toJson(), span.getAttributes().get(GenAiTracing.TOOL_CALL_RESULT), "the model saw this result");
    }

    @Test
    void aToolThatThrowsIsAnErrorAndStillThrows() throws Exception {
        assertThrows(IllegalStateException.class, () -> registry.execute(call("double_it", "{\"x\":13}")));
        SpanData span = rec.spans().get(0);
        assertEquals(StatusCode.ERROR, span.getStatus().getStatusCode());
        assertNull(span.getAttributes().get(GenAiTracing.TOOL_CALL_RESULT));
    }

    @Test
    void anUnknownToolRunsNothingSoItHasNoSpan() throws Exception {
        assertFalse(registry.execute(call("no_such_tool", "{}")).success());
        assertTrue(rec.spans().isEmpty());
    }
}
