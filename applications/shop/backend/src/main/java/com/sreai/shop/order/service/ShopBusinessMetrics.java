package com.sreai.shop.order.service;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Gauge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Transaction-aware business counters and periodically refreshed inventory/order gauges.
 * Success counters are emitted after commit, so a rolled-back checkout never appears as a sale.
 */
@Component
public class ShopBusinessMetrics {

    private static final Logger log = LoggerFactory.getLogger(ShopBusinessMetrics.class);

    private final MeterRegistry registry;
    private final JdbcTemplate jdbcTemplate;
    private final Map<String, AtomicLong> orderCounts = new ConcurrentHashMap<>();
    private final AtomicLong reservedUnits = new AtomicLong();
    private final AtomicLong snapshotLastSuccessSeconds = new AtomicLong();

    public ShopBusinessMetrics(MeterRegistry registry, JdbcTemplate jdbcTemplate) {
        this.registry = registry;
        this.jdbcTemplate = jdbcTemplate;
        for (String status : new String[]{"PENDING_PAYMENT", "PAID", "CANCELLED", "SHIPPED", "COMPLETED", "REFUNDED"}) {
            AtomicLong value = orderCounts.computeIfAbsent(status, ignored -> new AtomicLong());
            Gauge.builder("shop.orders.current", value, AtomicLong::get)
                    .description("Current order count by status")
                    .tag("status", status.toLowerCase(Locale.ROOT))
                    .register(registry);
        }
        Gauge.builder("shop.inventory.reserved.units", reservedUnits, AtomicLong::get)
                .description("Units currently reserved by unpaid orders")
                .register(registry);
        Gauge.builder("shop.business.snapshot.last.success.timestamp",
                        snapshotLastSuccessSeconds, AtomicLong::get)
                .description("Unix timestamp of the last successful business snapshot refresh")
                .baseUnit("seconds")
                .register(registry);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void initialRefresh() {
        refreshGauges();
    }

    @Scheduled(fixedDelayString = "${shop.metrics.refresh-ms:30000}",
            initialDelayString = "${shop.metrics.refresh-ms:30000}")
    public void refreshGauges() {
        try {
            Map<String, Long> counts = jdbcTemplate.query(
                    "select status, count(*) from shop_order group by status",
                    resultSet -> {
                        Map<String, Long> rows = new ConcurrentHashMap<>();
                        while (resultSet.next()) {
                            rows.put(resultSet.getString(1), resultSet.getLong(2));
                        }
                        return rows;
                    });
            orderCounts.forEach((status, value) -> value.set(counts.getOrDefault(status, 0L)));
            Long reserved = jdbcTemplate.queryForObject(
                    "select coalesce(sum(reserved), 0) from inventory_stock", Long.class);
            reservedUnits.set(reserved == null ? 0L : reserved);
            snapshotLastSuccessSeconds.set(Instant.now().getEpochSecond());
        } catch (RuntimeException ex) {
            log.warn("Unable to refresh shop business gauges: {}", ex.getMessage());
        }
    }

    public void orderCreated(String trafficSource) {
        // Prometheus reserves the "_created" suffix for timestamp metadata. "creations" keeps the
        // counter exportable as shop_order_creations_total across current and future clients.
        afterCommit(() -> increment("shop.order.creations", "traffic_source", normalizeTrafficSource(trafficSource)));
    }

    public void orderRejected(String reason) {
        increment("shop.order.rejected", "reason", reason);
    }

    public void paymentAttempted(String result) {
        afterCommit(() -> increment("shop.payment.attempts", "result", result));
    }

    public void orderCancelled(String reason) {
        afterCommit(() -> increment("shop.order.cancelled", "reason", reason));
    }

    public void refundCompleted(String stage) {
        afterCommit(() -> increment("shop.refund.completed", "stage", stage));
    }

    public void reservationSucceeded() {
        afterCommit(() -> increment("shop.inventory.reservations", "result", "success"));
    }

    public void reservationRejected(String result) {
        increment("shop.inventory.reservations", "result", result);
    }

    private void increment(String name, String tag, String value) {
        Counter.builder(name)
                .description("Shop transaction business event")
                .tag(tag, value)
                .register(registry)
                .increment();
    }

    private void afterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isActualTransactionActive()
                && TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    private static String normalizeTrafficSource(String source) {
        return "simulator".equalsIgnoreCase(source) ? "simulator" : "browser";
    }
}
