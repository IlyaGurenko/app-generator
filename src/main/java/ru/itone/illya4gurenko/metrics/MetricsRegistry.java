package ru.itone.illya4gurenko.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.binder.jvm.ClassLoaderMetrics;
import io.micrometer.core.instrument.binder.jvm.JvmGcMetrics;
import io.micrometer.core.instrument.binder.jvm.JvmMemoryMetrics;
import io.micrometer.core.instrument.binder.jvm.JvmThreadMetrics;
import io.micrometer.core.instrument.binder.system.ProcessorMetrics;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;

/**
 * Синглтон-реестр метрик приложения.
 * <p>
 * В отличие от Spring Boot Actuator здесь нет автоконфигурации: реестр создаётся вручную,
 * а стандартные JVM/process-метрики подключаются биндерами Micrometer.
 * Точка съёма — отдельный management-сервер {@link MetricsHttpServer} на порту 8090.
 * </p>
 */
public final class MetricsRegistry {

    private static final MetricsRegistry INSTANCE = new MetricsRegistry();

    private final PrometheusMeterRegistry registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
    private final JvmGcMetrics gcMetrics = new JvmGcMetrics();

    private MetricsRegistry() {
        new ClassLoaderMetrics().bindTo(registry);
        new JvmMemoryMetrics().bindTo(registry);
        new JvmThreadMetrics().bindTo(registry);
        new ProcessorMetrics().bindTo(registry);
        gcMetrics.bindTo(registry);
    }

    public static MetricsRegistry getInstance() {
        return INSTANCE;
    }

    /**
     * Возвращает (или регистрирует) счётчик.
     *
     * @param name имя метрики в стиле Micrometer, например {@code itone_generator_files_total}
     * @param tags пары {@code ключ, значение}
     */
    public Counter counter(String name, String... tags) {
        return Counter.builder(name).tags(tags).register(registry);
    }

    /**
     * Возвращает (или регистрирует) таймер.
     */
    public Timer timer(String name, String... tags) {
        return Timer.builder(name).tags(tags).register(registry);
    }

    /**
     * Возвращает (или регистрирует) распределение (например, размер файла).
     */
    public DistributionSummary summary(String name, String... tags) {
        return DistributionSummary.builder(name).tags(tags).register(registry);
    }

    /**
     * Отдаёт текущее состояние реестра в формате Prometheus.
     */
    public String scrape() {
        return registry.scrape();
    }

    /**
     * Освобождает ресурсы биндеров при остановке приложения.
     */
    public void close() {
        gcMetrics.close();
        registry.close();
    }
}
