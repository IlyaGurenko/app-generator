package ru.itone.illya4gurenko.tracing;

import com.sun.net.httpserver.Headers;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.propagation.ContextPropagators;
import io.opentelemetry.context.propagation.TextMapGetter;
import io.opentelemetry.context.propagation.TextMapPropagator;
import io.opentelemetry.context.propagation.TextMapSetter;
import io.opentelemetry.exporter.otlp.trace.OtlpGrpcSpanExporter;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.resources.Resource;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.export.BatchSpanProcessor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/**
 * Синглтон OpenTelemetry для generator-mock-files.
 * <p>
 * Модуль не использует Spring/Quarkus, поэтому SDK создаётся вручную:
 * OTLP gRPC exporter отправляет спаны в Grafana Tempo. Настройки берутся
 * из стандартных переменных окружения: {@code OTEL_SDK_DISABLED},
 * {@code OTEL_EXPORTER_OTLP_ENDPOINT}, {@code OTEL_SERVICE_NAME}.
 * </p>
 */
public final class TracingRegistry {

    private static final Logger log = LoggerFactory.getLogger(TracingRegistry.class);

    private static final TracingRegistry INSTANCE = new TracingRegistry();

    private static final String DEFAULT_ENDPOINT = "http://tempo:4317";
    private static final String DEFAULT_SERVICE_NAME = "generator-mock-files";

    private static final TextMapGetter<Headers> HEADERS_GETTER = new TextMapGetter<>() {
        @Override
        public Iterable<String> keys(Headers carrier) {
            return carrier.keySet();
        }

        @Override
        public String get(Headers carrier, String key) {
            return carrier == null ? null : carrier.getFirst(key);
        }
    };

    private static final TextMapSetter<Map<String, String>> MAP_SETTER = (carrier, key, value) -> {
        if (carrier != null && key != null && value != null) {
            carrier.put(key, value);
        }
    };

    private final OpenTelemetry openTelemetry;
    private final SdkTracerProvider tracerProvider;
    private final Tracer tracer;

    private TracingRegistry() {
        boolean disabled = parseBoolean(env("OTEL_SDK_DISABLED", "false"));
        if (disabled) {
            openTelemetry = OpenTelemetry.noop();
            tracerProvider = null;
            tracer = openTelemetry.getTracer(DEFAULT_SERVICE_NAME);
            log.info("OpenTelemetry tracing disabled (OTEL_SDK_DISABLED=true)");
            return;
        }

        String endpoint = env("OTEL_EXPORTER_OTLP_ENDPOINT", DEFAULT_ENDPOINT);
        String serviceName = env("OTEL_SERVICE_NAME", DEFAULT_SERVICE_NAME);

        Resource resource = Resource.getDefault().merge(Resource.create(Attributes.of(
                AttributeKey.stringKey("service.name"), serviceName)));

        SdkTracerProvider provider = SdkTracerProvider.builder()
                .setResource(resource)
                .addSpanProcessor(BatchSpanProcessor.builder(
                        OtlpGrpcSpanExporter.builder()
                                .setEndpoint(endpoint)
                                .build())
                        .build())
                .build();

        OpenTelemetry sdk = OpenTelemetrySdk.builder()
                .setTracerProvider(provider)
                .setPropagators(ContextPropagators.create(W3CTraceContextPropagator.getInstance()))
                .build();

        this.openTelemetry = sdk;
        this.tracerProvider = provider;
        this.tracer = sdk.getTracer(serviceName);
        log.info("OpenTelemetry tracing enabled: service={}, endpoint={}", serviceName, endpoint);
    }

    public static TracingRegistry getInstance() {
        return INSTANCE;
    }

    public Tracer tracer() {
        return tracer;
    }

    /**
     * Извлекает родительский контекст из входящих HTTP-заголовков (traceparent/tracestate).
     */
    public Context extractHttpHeaders(Headers headers) {
        TextMapPropagator propagator = openTelemetry.getPropagators().getTextMapPropagator();
        return propagator.extract(Context.root(), headers, HEADERS_GETTER);
    }

    /**
     * Записывает trace-заголовки текущего контекста в карту для исходящего HTTP-запроса.
     */
    public void injectTraceHeaders(Context context, Map<String, String> carrier) {
        TextMapPropagator propagator = openTelemetry.getPropagators().getTextMapPropagator();
        propagator.inject(context, carrier, MAP_SETTER);
    }

    /**
     * Возвращает trace-заголовки (traceparent/tracestate) для текущего активного контекста.
     */
    public Map<String, String> currentTraceHeaders() {
        java.util.Map<String, String> headers = new java.util.HashMap<>();
        injectTraceHeaders(Context.current(), headers);
        return headers;
    }

    /**
     * Принудительно отправляет накопленные спаны и освобождает ресурсы exporter'а.
     */
    public void close() {
        if (tracerProvider != null) {
            tracerProvider.close();
        }
    }

    private static String env(String name, String defaultValue) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? defaultValue : value;
    }

    private static boolean parseBoolean(String value) {
        return "true".equalsIgnoreCase(value) || "1".equals(value);
    }
}
