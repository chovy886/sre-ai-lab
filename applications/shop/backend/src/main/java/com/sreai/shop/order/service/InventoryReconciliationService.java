package com.sreai.shop.order.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

/**
 * Compares cached inventory totals with reservations in bounded reads from one consistent snapshot.
 */
@Service
public class InventoryReconciliationService {

    private static final Logger log = LoggerFactory.getLogger(InventoryReconciliationService.class);
    private static final int BATCH_SIZE = 500;

    private final JdbcTemplate jdbcTemplate;
    private final ShopBusinessMetrics metrics;
    private final TransactionTemplate snapshotTransaction;

    public InventoryReconciliationService(JdbcTemplate jdbcTemplate, ShopBusinessMetrics metrics,
                                          PlatformTransactionManager transactionManager) {
        this.jdbcTemplate = jdbcTemplate;
        this.metrics = metrics;
        this.snapshotTransaction = new TransactionTemplate(transactionManager);
        snapshotTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        snapshotTransaction.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        snapshotTransaction.setReadOnly(true);
    }

    @Scheduled(fixedDelayString = "${shop.inventory.reconcile-ms:300000}",
            initialDelayString = "${shop.inventory.reconcile-initial-ms:300000}")
    public void reconcile() {
        try {
            Reconciliation result = snapshotTransaction.execute(status -> scanBatches());
            if (result == null) {
                throw new IllegalStateException("Inventory reconciliation transaction returned no result");
            }
            metrics.inventoryReconciled(result.mismatchedSkus(), result.differenceUnits());
        } catch (RuntimeException ex) {
            metrics.inventoryReconciliationFailed();
            log.warn("Could not reconcile reserved inventory: {}", ex.getClass().getSimpleName());
        }
    }

    private Reconciliation scanBatches() {
        long cursor = 0;
        long mismatchedSkus = 0;
        long differenceUnits = 0;
        while (true) {
            List<Difference> batch = jdbcTemplate.query(
                    """
                    select sku_keys.sku_id, coalesce(stock.reserved, 0) as stock_reserved,
                           coalesce(active.quantity, 0) as active_quantity
                    from (
                        select sku_id from inventory_stock
                        union
                        select sku_id from inventory_reservation where status = 'RESERVED'
                    ) sku_keys
                    left join inventory_stock stock on stock.sku_id = sku_keys.sku_id
                    left join (
                        select sku_id, sum(quantity) as quantity
                        from inventory_reservation
                        where status = 'RESERVED'
                        group by sku_id
                    ) active on active.sku_id = sku_keys.sku_id
                    where sku_keys.sku_id > ?
                    order by sku_keys.sku_id
                    limit ?
                    """,
                    (resultSet, rowNumber) -> new Difference(
                            resultSet.getLong(1),
                            resultSet.getLong(2),
                            resultSet.getLong(3)),
                    cursor, BATCH_SIZE);
            if (batch.isEmpty()) {
                return new Reconciliation(mismatchedSkus, differenceUnits);
            }
            for (Difference row : batch) {
                if (row.stockReserved() != row.activeReservations()) {
                    mismatchedSkus++;
                    differenceUnits = Math.addExact(
                            differenceUnits, Math.abs(row.stockReserved() - row.activeReservations()));
                }
                cursor = row.skuId();
            }
        }
    }

    record Difference(long skuId, long stockReserved, long activeReservations) {
    }

    record Reconciliation(long mismatchedSkus, long differenceUnits) {
    }
}
