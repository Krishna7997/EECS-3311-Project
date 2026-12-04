package com.maplecfo.telemetry;

import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.api.trace.TracerProvider;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.ContextKey;
import io.opentelemetry.context.Scope;

/**
 * GenAI trace records (OpenTelemetry semantic conventions) for the agent's own model and tool calls.
 *
 * <p>MapleCFO calls Claude through its own HTTP client, so no automatic instrumentation sees those calls.
 * {@link com.maplecfo.agent.llm.ClaudeClientAdapter} and {@link com.maplecfo.agent.ToolRegistry} start their
 * spans with {@link #tracer()}. The tracer travels in the OpenTelemetry {@link Context}: the evaluation session
 * {@link #activate activates} a tracer that exports to the current input's OTLP endpoint, and everywhere else
 * (GUI, CLI, tests) the no-op tracer is used, so nothing is recorded and no message JSON is built.
 * No global OpenTelemetry instance is registered.
 */
public final class GenAiTracing {

    public static final AttributeKey<String> OPERATION_NAME = AttributeKey.stringKey("gen_ai.operation.name");
    public static final AttributeKey<String> REQUEST_MODEL = AttributeKey.stringKey("gen_ai.request.model");
    public static final AttributeKey<String> INPUT_MESSAGES = AttributeKey.stringKey("gen_ai.input.messages");
    public static final AttributeKey<String> OUTPUT_MESSAGES = AttributeKey.stringKey("gen_ai.output.messages");
    public static final AttributeKey<String> TOOL_NAME = AttributeKey.stringKey("gen_ai.tool.name");
    public static final AttributeKey<String> TOOL_CALL_ARGUMENTS = AttributeKey.stringKey("gen_ai.tool.call.arguments");
    public static final AttributeKey<String> TOOL_CALL_RESULT = AttributeKey.stringKey("gen_ai.tool.call.result");

    private static final ContextKey<Tracer> TRACER = ContextKey.named("maplecfo-genai-tracer");
    private static final Tracer NOOP = TracerProvider.noop().get("com.maplecfo");

    private GenAiTracing() {
    }

    /** Spans started on this thread use {@code tracer} until the returned scope is closed. */
    public static Scope activate(Tracer tracer) {
        return Context.current().with(TRACER, tracer).makeCurrent();
    }

    /** The active tracer, or a no-op tracer when no evaluation input is being traced. */
    public static Tracer tracer() {
        Tracer t = Context.current().get(TRACER);
        return t == null ? NOOP : t;
    }
}
