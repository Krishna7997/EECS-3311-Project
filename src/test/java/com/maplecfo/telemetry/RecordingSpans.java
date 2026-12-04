package com.maplecfo.telemetry;

import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.sdk.common.CompletableResultCode;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import io.opentelemetry.sdk.trace.export.SpanExporter;

import java.util.Collection;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Test helper: keeps finished spans in memory instead of sending them anywhere. */
public final class RecordingSpans implements SpanExporter, AutoCloseable {

    private final List<SpanData> spans = new CopyOnWriteArrayList<>();
    private final SdkTracerProvider provider =
            SdkTracerProvider.builder().addSpanProcessor(SimpleSpanProcessor.create(this)).build();

    public Tracer tracer() {
        return provider.get("test");
    }

    public List<SpanData> spans() {
        return List.copyOf(spans);
    }

    /** Spans whose gen_ai.operation.name is {@code operation}, in the order they ended. */
    public List<SpanData> operation(String operation) {
        return spans.stream().filter(s -> operation.equals(s.getAttributes().get(GenAiTracing.OPERATION_NAME)))
                .toList();
    }

    /** Every name, attribute and status text of every span, to check that a secret appears nowhere. */
    public String everything() {
        StringBuilder b = new StringBuilder();
        for (SpanData s : spans) {
            b.append(s.getName()).append('|').append(s.getAttributes()).append('|')
                    .append(s.getStatus().getDescription()).append('|').append(s.getResource()).append('\n');
        }
        return b.toString();
    }

    @Override
    public CompletableResultCode export(Collection<SpanData> batch) {
        spans.addAll(batch);
        return CompletableResultCode.ofSuccess();
    }

    @Override
    public CompletableResultCode flush() {
        return CompletableResultCode.ofSuccess();
    }

    @Override
    public CompletableResultCode shutdown() {
        return CompletableResultCode.ofSuccess();
    }

    @Override
    public void close() {
        provider.close();
    }
}
