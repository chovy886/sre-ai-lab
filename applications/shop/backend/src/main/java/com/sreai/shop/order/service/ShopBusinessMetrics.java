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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Transaction-aware business counters and periodically refreshed inventory/order gauges.
 * Success counters are emitted after commit, so a rolled-back checkout never appears as a sale.
 */
@Component
public class ShopBusinessMetrics {

    private static final Logger log = LoggerFactory.getLogger(ShopBusinessMetrics.class);

    private final MeterRegistry registry;
    private final JdbcTemplate jdbcTemplate;
    private final AtomicReference<BusinessSnapshot> businessSnapshot;
    private final AtomicReference<ExpirySnapshot> expirySnapshot;
    private final Counter expiryFailures;
    private final AtomicReference<ReconciliationSnapshot> reconciliationSnapshot;
    private final Counter reconciliationFailures;
    private final TransactionTemplate snapshotTransaction;

    public ShopBusinessMetrics(MeterRegistry registry, JdbcTemplate jdbcTemplate,
                               PlatformTransactionManager transactionManager) {
        this.registry = registry;
        this.jdbcTemplate = jdbcTemplate;
        this.snapshotTransaction = new TransactionTemplate(transactionManager);
        snapshotTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        snapshotTransaction.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        snapshotTransaction.setReadOnly(true);
        Map<String, Long> initialOrderCounts = new HashMap<>();
        for (String status : new String[]{"PENDING_PAYMENT", "PAID", "CANCELLED", "SHIPPED", "COMPLETED", "REFUNDED"}) {
            initialOrderCounts.put(status, 0L);
        }
        businessSnapshot = new AtomicReference<>(new BusinessSnapshot(Map.copyOf(initialOrderCounts), 0L, 0L));
        expirySnapshot = new AtomicReference<>(new ExpirySnapshot(0L, 0L));
        reconciliationSnapshot = new AtomicReference<>(new ReconciliationSnapshot(0L, 0L, 0L));
        for (String status : new String[]{"PENDING_PAYMENT", "PAID", "CANCELLED", "SHIPPED", "COMPLETED", "REFUNDED"}) {
            Gauge.builder("shop.orders.current", businessSnapshot,
                            snapshot -> snapshot.get().orderCounts().getOrDefault(status, 0L))
                    .description("Current order count by status")
                    .tag("status", status.toLowerCase(Locale.ROOT))
                    .register(registry);
        }
        Gauge.builder("shop.inventory.reserved.units", businessSnapshot,
                        snapshot -> snapshot.get().reservedUnits())
                .description("Units currently reserved by unpaid orders")
                .register(registry);
        Gauge.builder("shop.business.snapshot.last.success.timestamp",
                        businessSnapshot, snapshot -> snapshot.get().successMillis() / 1000.0)
                .description("Unix timestamp of the last successful business snapshot refresh")
                .baseUnit("seconds")
                .register(registry);
        Gauge.builder("shop.order.expiry.overdue.pending", expirySnapshot,
                        snapshot -> snapshot.get().overduePending())
                .description("Overdue unpaid orders observed after a complete expiry scan")
                .register(registry);
        Gauge.builder("shop.order.expiry.last.success.timestamp",
                        expirySnapshot, snapshot -> snapshot.get().successMillis() / 1000.0)
                .description("Unix timestamp of the last complete successful expiry scan")
                .baseUnit("seconds")
                .register(registry);
        expiryFailures = Counter.builder("shop.order.expiry.failures")
                .description("Expiry scan or order compensation failures")
                .register(registry);
        Gauge.builder("shop.inventory.reconciliation.mismatched.skus", reconciliationSnapshot,
                        snapshot -> snapshot.get().mismatchedSkus())
                .description("SKUs whose reserved stock differs from active reservations")
                .register(registry);
        Gauge.builder("shop.inventory.reconciliation.difference.units", reconciliationSnapshot,
                        snapshot -> snapshot.get().differenceUnits())
                .description("Sum of absolute reserved stock differences")
                .register(registry);
        Gauge.builder("shop.inventory.reconciliation.last.success.timestamp",
                        reconciliationSnapshot, snapshot -> snapshot.get().successMillis() / 1000.0)
                .description("Unix timestamp of the last complete successful inventory reconciliation")
                .baseUnit("seconds")
                .register(registry);
        reconciliationFailures = Counter.builder("shop.inventory.reconciliation.failures")
                .description("Inventory reconciliation failures")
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
            BusinessSnapshot snapshot = snapshotTransaction.execute(status -> loadSnapshot());
            if (snapshot == null) {
                throw new IllegalStateException("Business snapshot transaction returned no result");
            }
            businessSnapshot.set(new BusinessSnapshot(
                    snapshot.orderCounts(), snapshot.reservedUnits(), Instant.now().toEpochMilli()));
        } catch (RuntimeException ex) {
            log.warn("Unable to refresh shop business gauges: {}", ex.getClass().getSimpleName());
        }
    }

    private BusinessSnapshot loadSnapshot() {
        Map<String, Long> counts = jdbcTemplate.query(
                "select status, count(*) from shop_order group by status",
                resultSet -> {
                    Map<String, Long> rows = new HashMap<>();
                    while (resultSet.next()) {
                        rows.put(resultSet.getString(1), resultSet.getLong(2));
                    }
                    return rows;
                });
        Long reserved = jdbcTemplate.queryForObject(
                "select coalesce(sum(reserved), 0) from inventory_stock", Long.class);
        return new BusinessSnapshot(Map.copyOf(counts), reserved == null ? 0L : reserved, 0L);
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

    public void paymentRejectedAsExpired() {
        increment("shop.payment.attempts", "result", "expired");
    }

    public void expiryScanSucceeded(long overduePending) {
        expirySnapshot.set(new ExpirySnapshot(overduePending, Instant.now().toEpochMilli()));
    }

    public void expiryScanFailed() {
        expiryFailures.increment();
    }

    public void inventoryReconciled(long mismatchedSkus, long differenceUnits) {
        reconciliationSnapshot.set(new ReconciliationSnapshot(
                mismatchedSkus, differenceUnits, Instant.now().toEpochMilli()));
    }

    public void inventoryReconciliationFailed() {
        reconciliationFailures.increment();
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

    private record BusinessSnapshot(Map<String, Long> orderCounts, long reservedUnits, long successMillis) {
    }

    private record ExpirySnapshot(long overduePending, long successMillis) {
    }

    private record ReconciliationSnapshot(long mismatchedSkus, long differenceUnits, long successMillis) {
    }
}
