package com.sreai.shop.order.service;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ShopBusinessMetricsTest {

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
    private final PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
    private ShopBusinessMetrics metrics;

    @BeforeEach
    void setUp() {
        TransactionStatus transaction = mock(TransactionStatus.class);
        when(transactionManager.getTransaction(any(TransactionDefinition.class))).thenReturn(transaction);
        metrics = new ShopBusinessMetrics(registry, jdbcTemplate, transactionManager);
    }

    @Test
    @SuppressWarnings("unchecked")
    void failedSecondQueryKeepsEveryPublishedValueAndRecoveryAdvancesThemTogether() {
        when(jdbcTemplate.query(startsWith("select status"), any(ResultSetExtractor.class)))
                .thenReturn(Map.of("PAID", 2L, "CANCELLED", 1L));
        when(jdbcTemplate.queryForObject(startsWith("select coalesce(sum(reserved)"), eq(Long.class)))
                .thenReturn(4L);
        metrics.refreshGauges();
        double firstTimestamp = gauge("shop.business.snapshot.last.success.timestamp");
        assertThat(gauge("shop.orders.current", "status", "paid")).isEqualTo(2);
        assertThat(gauge("shop.orders.current", "status", "cancelled")).isEqualTo(1);
        assertThat(gauge("shop.inventory.reserved.units")).isEqualTo(4);
        assertThat(firstTimestamp).isPositive();
        verify(transactionManager).getTransaction(org.mockito.ArgumentMatchers.argThat(
                definition -> definition.isReadOnly()
                        && definition.getIsolationLevel() == TransactionDefinition.ISOLATION_REPEATABLE_READ));

        when(jdbcTemplate.query(startsWith("select status"), any(ResultSetExtractor.class)))
                .thenReturn(Map.of("PAID", 9L, "CANCELLED", 8L));
        when(jdbcTemplate.queryForObject(startsWith("select coalesce(sum(reserved)"), eq(Long.class)))
                .thenThrow(new DataAccessResourceFailureException("second query failed"));
        metrics.refreshGauges();

        assertThat(gauge("shop.orders.current", "status", "paid")).isEqualTo(2);
        assertThat(gauge("shop.orders.current", "status", "cancelled")).isEqualTo(1);
        assertThat(gauge("shop.inventory.reserved.units")).isEqualTo(4);
        assertThat(gauge("shop.business.snapshot.last.success.timestamp")).isEqualTo(firstTimestamp);

        when(jdbcTemplate.queryForObject(startsWith("select coalesce(sum(reserved)"), eq(Long.class)))
                .thenReturn(7L);
        metrics.refreshGauges();
        assertThat(gauge("shop.orders.current", "status", "paid")).isEqualTo(9);
        assertThat(gauge("shop.orders.current", "status", "cancelled")).isEqualTo(8);
        assertThat(gauge("shop.inventory.reserved.units")).isEqualTo(7);
        assertThat(gauge("shop.business.snapshot.last.success.timestamp")).isGreaterThan(firstTimestamp);
    }

    @Test
    void firstQueryFailureLeavesInitialSnapshotUnpublished() {
        when(jdbcTemplate.query(startsWith("select status"), any(ResultSetExtractor.class)))
                .thenThrow(new DataAccessResourceFailureException("database unavailable"));
        metrics.refreshGauges();
        assertThat(gauge("shop.orders.current", "status", "paid")).isZero();
        assertThat(gauge("shop.inventory.reserved.units")).isZero();
        assertThat(gauge("shop.business.snapshot.last.success.timestamp")).isZero();
    }

    private double gauge(String name, String... tags) {
        return registry.get(name).tags(tags).gauge().value();
    }
}
