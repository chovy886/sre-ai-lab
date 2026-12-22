package com.sreai.shop.common.metrics;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.config.MeterFilter;
import org.springframework.boot.actuate.autoconfigure.metrics.MeterRegistryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class HttpMetricsConfig {

    @Bean
    MeterRegistryCustomizer<MeterRegistry> businessRouteHttpMetrics() {
        return registry -> registry.config().meterFilter(
                MeterFilter.deny(id -> "http.server.requests".equals(id.getName())
                        && id.getTag("uri") != null
                        && id.getTag("uri").startsWith("/actuator")));
    }
}
