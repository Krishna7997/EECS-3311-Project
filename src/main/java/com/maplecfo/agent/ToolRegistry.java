package com.maplecfo.agent;

import com.maplecfo.agent.llm.ToolCall;
import com.maplecfo.agent.llm.ToolSchema;
import com.maplecfo.telemetry.GenAiTracing;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.context.Scope;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** All tools the agent may call, looked up by name. */
public class ToolRegistry {

    private final Map<String, FinanceTool> tools = new LinkedHashMap<>();

    public void register(FinanceTool t) {
        if (tools.containsKey(t.name())) {
            throw new IllegalArgumentException("Tool already registered: " + t.name());
        }
        tools.put(t.name(), t);
    }

    public List<ToolSchema> schemas() {
        return tools.values().stream().map(FinanceTool::toSchema).toList();
    }

    public List<String> names() {
        return List.copyOf(tools.keySet());
    }

    public ToolResult execute(ToolCall call) {
        FinanceTool t = tools.get(call.name());
        if (t == null) { // no tool runs, so there is no execute_tool span
            return ToolResult.error(call.id(), "Unknown tool '" + call.name() + "'. Available: " + tools.keySet());
        }
        Span span = GenAiTracing.tracer().spanBuilder("execute_tool " + t.name())
                .setAttribute(GenAiTracing.OPERATION_NAME, "execute_tool")
                .setAttribute(GenAiTracing.TOOL_NAME, t.name())
                .startSpan();
        if (span.isRecording()) {
            span.setAttribute(GenAiTracing.TOOL_CALL_ARGUMENTS, String.valueOf(call.arguments()));
        }
        try (Scope ignored = span.makeCurrent()) {
            ToolResult result = t.execute(call.id(), call.arguments());
            if (span.isRecording()) {
                span.setAttribute(GenAiTracing.TOOL_CALL_RESULT, result.toJson());
            }
            if (result.success()) {
                span.setStatus(StatusCode.OK);
            } else {
                span.setStatus(StatusCode.ERROR, result.error());
            }
            return result;
        } catch (RuntimeException e) {
            span.setStatus(StatusCode.ERROR, "The tool failed: " + e.getClass().getSimpleName());
            throw e;
        } finally {
            span.end();
        }
    }
}
