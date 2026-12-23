package com.sreai.shop;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;

import javax.sql.DataSource;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.SQLException;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "shop.order.expiry-scan-initial-ms=3600000",
                "shop.metrics.refresh-ms=3600000",
                "shop.inventory.reconcile-initial-ms=3600000"
        })
@ActiveProfiles("test")
class ShopHealthIntegrationTest {

    static final AtomicBoolean DATABASE_AVAILABLE = new AtomicBoolean(true);

    @LocalManagementPort
    private int managementPort;

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @Test
    void readinessTracksDatabaseWhileLivenessStaysUpAndRecoversAutomatically() throws Exception {
        assertHealth("liveness", 200, "UP");
        assertHealth("readiness", 200, "UP");

        DATABASE_AVAILABLE.set(false);
        try {
            assertHealth("liveness", 200, "UP");
            assertHealth("readiness", 503, "DOWN");
        } finally {
            DATABASE_AVAILABLE.set(true);
        }

        assertHealth("readiness", 200, "UP");
    }

    private void assertHealth(String group, int expectedStatus, String expectedHealth) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + managementPort + "/actuator/health/" + group))
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(expectedStatus);
        assertThat(response.body()).isEqualTo("{\"status\":\"" + expectedHealth + "\"}");
    }

    @TestConfiguration
    static class SwitchableDatabase {

        @Bean
        @Primary
        DataSource dataSource(DataSourceProperties properties) {
            HikariDataSource database = properties.initializeDataSourceBuilder()
                    .type(HikariDataSource.class)
                    .build();
            return (DataSource) Proxy.newProxyInstance(
                    DataSource.class.getClassLoader(),
                    new Class<?>[]{DataSource.class},
                    (proxy, method, args) -> {
                        if ("getConnection".equals(method.getName()) && !DATABASE_AVAILABLE.get()) {
                            throw new SQLException("Test database deliberately unavailable");
                        }
                        try {
                            return method.invoke(database, args);
                        } catch (InvocationTargetException ex) {
                            throw ex.getCause();
                        }
                    });
        }
    }
}
