package ru.itone.illya4gurenko.tracing;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;

import java.io.IOException;

/**
 * Обёртка над {@link HttpHandler}, создающая server-span OpenTelemetry
 * для входящего HTTP-запроса и подхватывающая traceparent из заголовков.
 */
public final class TracingHttpHandler implements HttpHandler {

    private final HttpHandler delegate;
    private final String spanName;

    /**
     * Создаёт трассирующую обёртку для переданного HTTP-обработчика с указанным именем спана.
     */
    public TracingHttpHandler(HttpHandler delegate, String spanName) {
        this.delegate = delegate;
        this.spanName = spanName;
    }

    /**
     * Извлекает контекст трассировки из заголовков запроса, открывает server-span и передаёт обработку делегату.
     */
    @Override
    public void handle(HttpExchange exchange) throws IOException {
        TracingRegistry tracing = TracingRegistry.getInstance();
        Context parent = tracing.extractHttpHeaders(exchange.getRequestHeaders());
        Span span = tracing.tracer().spanBuilder(spanName)
                .setSpanKind(SpanKind.SERVER)
                .setParent(parent)
                .setAttribute("http.request.method", exchange.getRequestMethod())
                .setAttribute("url.path", exchange.getRequestURI().getPath())
                .startSpan();

        try (Scope ignored = span.makeCurrent()) {
            delegate.handle(exchange);
        } catch (IOException | RuntimeException e) {
            span.recordException(e);
            span.setStatus(StatusCode.ERROR, e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
            throw e;
        } finally {
            span.end();
        }
    }
}
