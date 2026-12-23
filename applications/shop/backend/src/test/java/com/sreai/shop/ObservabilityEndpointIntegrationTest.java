package com.sreai.shop;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "shop.order.expiry-scan-initial-ms=3600000",
                "shop.metrics.refresh-ms=3600000"
        })
@ActiveProfiles("test")
@AutoConfigureObservability
class ObservabilityEndpointIntegrationTest {

    @LocalServerPort
    private int applicationPort;

    @LocalManagementPort
    private int managementPort;

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @Test
    void prometheusIsIsolatedOnManagementPortAndExportsBusinessAndHttpMetrics() throws Exception {
        HttpResponse<String> business = get(applicationPort, "/api/store/categories");
        assertThat(business.statusCode()).isEqualTo(200);
        assertThat(business.headers().firstValue("X-Request-Id")).isPresent();

        HttpResponse<String> mainPortActuator = get(applicationPort, "/actuator/prometheus");
        assertThat(mainPortActuator.statusCode()).isEqualTo(404);

        HttpResponse<String> scrape = get(managementPort, "/actuator/prometheus");
        assertThat(scrape.statusCode()).isEqualTo(200);
        assertThat(scrape.body())
                .contains("http_server_requests_seconds_bucket{")
                .contains("le=\"0.05\"")
                .contains("le=\"0.1\"")
                .contains("uri=\"/api/store/categories\"")
                .contains("shop_business_snapshot_last_success_timestamp_seconds")
                .contains("shop_order_expiry_overdue_pending")
                .contains("shop_order_expiry_last_success_timestamp_seconds")
                .contains("shop_order_expiry_failures_total")
                .contains("shop_inventory_reconciliation_mismatched_skus")
                .contains("shop_inventory_reconciliation_difference_units")
                .contains("shop_inventory_reconciliation_last_success_timestamp_seconds")
                .contains("shop_inventory_reconciliation_failures_total")
                .contains("jvm_memory_used_bytes")
                .contains("jvm_threads_live_threads")
                .contains("hikaricp_connections_active")
                .contains("hikaricp_connections_pending")
                .doesNotContain("uri=\"/actuator");
        assertThat(get(managementPort, "/actuator/info").statusCode()).isEqualTo(200);
        HttpResponse<String> liveness = get(managementPort, "/actuator/health/liveness");
        assertThat(liveness.statusCode()).isEqualTo(200);
        assertThat(liveness.body()).isEqualTo("{\"status\":\"UP\"}");
        HttpResponse<String> readiness = get(managementPort, "/actuator/health/readiness");
        assertThat(readiness.statusCode()).isEqualTo(200);
        assertThat(readiness.body()).isEqualTo("{\"status\":\"UP\"}");
        assertThat(get(applicationPort, "/actuator/health/readiness").statusCode()).isEqualTo(404);
        assertThat(get(applicationPort, "/livez").statusCode()).isIn(401, 404);
        assertThat(get(applicationPort, "/readyz").statusCode()).isIn(401, 404);
    }

    private HttpResponse<String> get(int port, String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
