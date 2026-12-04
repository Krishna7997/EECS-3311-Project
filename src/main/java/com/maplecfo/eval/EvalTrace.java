package com.maplecfo.eval;

import com.fasterxml.jackson.databind.JsonNode;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.exporter.otlp.http.trace.OtlpHttpSpanExporter;
import io.opentelemetry.exporter.otlp.http.trace.OtlpHttpSpanExporterBuilder;
import io.opentelemetry.sdk.common.CompletableResultCode;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import io.opentelemetry.sdk.trace.export.SpanExporter;

import java.time.Duration;
import java.util.Collection;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;

/**
 * The trace exporter for one evaluation input, following the KUMA template's {@code EvalTrace}: a private
 * tracer provider that sends each finished span to the input's OTLP endpoint, and a check that every export
 * really succeeded. Nothing is registered globally.
 */
final class EvalTrace implements AutoCloseable {

    static final String ENDPOINT = "OTEL_EXPORTER_OTLP_TRACES_ENDPOINT";
    static final String PROTOCOL = "OTEL_EXPORTER_OTLP_TRACES_PROTOCOL";
    static final String HEADERS = "OTEL_EXPORTER_OTLP_TRACES_HEADERS";
    static final String SCOPE = "com.maplecfo.eval";

    private final CheckedExporter exporter;
    private final SdkTracerProvider provider;

    EvalTrace(SpanExporter delegate) {
        this.exporter = new CheckedExporter(delegate);
        this.provider = SdkTracerProvider.builder().addSpanProcessor(SimpleSpanProcessor.create(exporter)).build();
    }

    /**
     * Builds the exporter from the input's {@code "otlp"} object (endpoint, protocol and headers as the runner's
     * OTEL_EXPORTER_OTLP_TRACES_* settings). Error messages name the setting, never its value, because the
     * headers carry the token.
     *
     * @throws IllegalArgumentException when the settings are missing or unusable
     */
    static EvalTrace fromOtlp(JsonNode otlp) {
        if (otlp == null || !otlp.isObject()) {
            throw new IllegalArgumentException("the input has no \"otlp\" object");
        }
        String endpoint = otlp.path(ENDPOINT).asText("").trim();
        if (endpoint.isEmpty()) {
            throw new IllegalArgumentException("\"otlp\" has no " + ENDPOINT);
        }
        String protocol = otlp.path(PROTOCOL).asText("http/protobuf").trim();
        if (!protocol.equals("http/protobuf")) {
            throw new IllegalArgumentException(PROTOCOL + " must be http/protobuf");
        }
        OtlpHttpSpanExporterBuilder builder = OtlpHttpSpanExporter.builder().setTimeout(Duration.ofSeconds(3));
        try {
            builder.setEndpoint(endpoint);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(ENDPOINT + " is not a valid http(s) URL");
        }
        // "key=value,key2=value2" (OTel environment-variable format); the value may contain '='.
        for (String pair : otlp.path(HEADERS).asText("").split(",")) {
            if (pair.isBlank()) {
                continue;
            }
            int eq = pair.indexOf('=');
            if (eq <= 0) {
                throw new IllegalArgumentException(HEADERS + " is not in key=value form");
            }
            builder.addHeader(pair.substring(0, eq).trim(), pair.substring(eq + 1).trim());
        }
        return new EvalTrace(builder.build());
    }

    Tracer tracer() {
        return provider.get(SCOPE);
    }

    /**
     * Flushes, then reports whether at least one span was exported and every export succeeded. Only then may
     * the reply say {@code telemetry_export_ok: true}.
     */
    boolean delivered() {
        boolean flushed = provider.forceFlush().join(4, TimeUnit.SECONDS).isSuccess();
        return flushed && !exporter.exports.isEmpty()
                && CompletableResultCode.ofAll(exporter.exports).join(4, TimeUnit.SECONDS).isSuccess();
    }

    @Override
    public void close() {
        provider.close();
    }

    /** Remembers the result of every export so {@link #delivered()} can check them all. */
    private static final class CheckedExporter implements SpanExporter {
        private final SpanExporter delegate;
        private final Collection<CompletableResultCode> exports = new ConcurrentLinkedQueue<>();

        CheckedExporter(SpanExporter delegate) {
            this.delegate = delegate;
        }

        @Override
        public CompletableResultCode export(Collection<SpanData> spans) {
            CompletableResultCode result = delegate.export(spans);
            exports.add(result);
            return result;
        }

        @Override
        public CompletableResultCode flush() {
            return delegate.flush();
        }

        @Override
        public CompletableResultCode shutdown() {
            return delegate.shutdown();
        }
    }
}
