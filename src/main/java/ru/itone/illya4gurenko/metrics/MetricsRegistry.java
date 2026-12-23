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
 * Синглтон-реестр метрик приложения на базе Micrometer и Prometheus.
 * Регистрирует стандартные биндеры JVM и предоставляет доступ к прикладным счётчикам, таймерам и гистограммам.
 */
public final class MetricsRegistry {

    private static final MetricsRegistry INSTANCE = new MetricsRegistry();

    private final PrometheusMeterRegistry registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
    private final JvmGcMetrics gcMetrics = new JvmGcMetrics();

    /**
     * Инициализирует реестр Prometheus и подключает стандартные биндеры метрик JVM и процессора.
     */
    private MetricsRegistry() {
        new ClassLoaderMetrics().bindTo(registry);
        new JvmMemoryMetrics().bindTo(registry);
        new JvmThreadMetrics().bindTo(registry);
        new ProcessorMetrics().bindTo(registry);
        gcMetrics.bindTo(registry);
    }

    /**
     * Возвращает единственный экземпляр реестра метрик.
     */
    public static MetricsRegistry getInstance() {
        return INSTANCE;
    }

    /**
     * Возвращает существующий или регистрирует новый счётчик Micrometer с указанными тегами.
     */
    public Counter counter(String name, String... tags) {
        return Counter.builder(name).tags(tags).register(registry);
    }

    /**
     * Возвращает существующий или регистрирует новый таймер Micrometer с указанными тегами.
     */
    public Timer timer(String name, String... tags) {
        return Timer.builder(name).tags(tags).register(registry);
    }

    /**
     * Возвращает существующее или регистрирует новое распределение значений с указанными тегами.
     */
    public DistributionSummary summary(String name, String... tags) {
        return DistributionSummary.builder(name).tags(tags).register(registry);
    }

    /**
     * Возвращает текущий снимок всех метрик реестра в текстовом формате Prometheus.
     */
    public String scrape() {
        return registry.scrape();
    }

    /**
     * Освобождает ресурсы биндеров и закрывает реестр метрик при остановке приложения.
     */
    public void close() {
        gcMetrics.close();
        registry.close();
    }
}
