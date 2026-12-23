package com.sreai.shop.order.service;

import com.sreai.shop.order.repository.ShopOrderRepository;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ShopOperationsObservabilityTest {

    @Test
    void emptyExpiryBatchIsSuccessful() {
        ShopOrderRepository orders = mock(ShopOrderRepository.class);
        OrderExpiryTransactionService expiry = mock(OrderExpiryTransactionService.class);
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ShopBusinessMetrics metrics = mock(ShopBusinessMetrics.class);
        when(orders.findExpiredPendingIds(any(), any())).thenReturn(List.of());
        when(jdbc.queryForObject(startsWith("select count(*)"), eq(Long.class),
                any(LocalDateTime.class))).thenReturn(0L);
        OrderExpiryService service = new OrderExpiryService(orders, expiry, jdbc, metrics);

        service.scan();

        verify(metrics).expiryScanSucceeded(0);
        verify(metrics, never()).expiryScanFailed();
        verify(expiry, never()).expireOne(anyLong());
    }

    @Test
    void partialExpiryFailureContinuesOtherOrdersAndNextCleanScanRecovers() {
        ShopOrderRepository orders = mock(ShopOrderRepository.class);
        OrderExpiryTransactionService expiry = mock(OrderExpiryTransactionService.class);
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ShopBusinessMetrics metrics = mock(ShopBusinessMetrics.class);
        when(orders.findExpiredPendingIds(any(), any())).thenReturn(List.of(11L, 22L, 33L), List.of(22L));
        when(expiry.expireOne(22L)).thenThrow(new DataAccessResourceFailureException("one order failed"));
        OrderExpiryService service = new OrderExpiryService(orders, expiry, jdbc, metrics);

        service.scan();

        verify(expiry).expireOne(11L);
        verify(expiry).expireOne(22L);
        verify(expiry).expireOne(33L);
        verify(metrics, times(1)).expiryScanFailed();
        verify(metrics, never()).expiryScanSucceeded(anyLong());
        verify(jdbc, never()).queryForObject(anyString(), eq(Long.class), any(LocalDateTime.class));

        doReturn(true).when(expiry).expireOne(22L);
        when(jdbc.queryForObject(startsWith("select count(*)"), eq(Long.class),
                any(LocalDateTime.class))).thenReturn(0L);
        service.scan();

        verify(expiry, times(2)).expireOne(22L);
        verify(metrics).expiryScanSucceeded(0);
        verify(metrics, times(1)).expiryScanFailed();
    }

    @Test
    void failedOverdueQueryCountsFailureWithoutPublishingSuccess() {
        ShopOrderRepository orders = mock(ShopOrderRepository.class);
        OrderExpiryTransactionService expiry = mock(OrderExpiryTransactionService.class);
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ShopBusinessMetrics metrics = mock(ShopBusinessMetrics.class);
        when(orders.findExpiredPendingIds(any(), any()))
                .thenThrow(new DataAccessResourceFailureException("database unavailable"));
        OrderExpiryService service = new OrderExpiryService(orders, expiry, jdbc, metrics);

        service.scan();

        verify(metrics).expiryScanFailed();
        verify(metrics, never()).expiryScanSucceeded(anyLong());
        verify(expiry, never()).expireOne(anyLong());
    }

    @Test
    @SuppressWarnings("unchecked")
    void emptyInventoryBatchPublishesZeroAndCleanRecoveryPublishesMismatch() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ShopBusinessMetrics metrics = mock(ShopBusinessMetrics.class);
        PlatformTransactionManager transactionManager = transactionManager();
        when(jdbc.query(startsWith("select sku_keys.sku_id"), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.<InventoryReconciliationService.Difference>of(),
                        List.of(new InventoryReconciliationService.Difference(1, 5, 7)),
                        List.<InventoryReconciliationService.Difference>of());
        InventoryReconciliationService service =
                new InventoryReconciliationService(jdbc, metrics, transactionManager);

        service.reconcile();
        verify(metrics).inventoryReconciled(0, 0);

        service.reconcile();
        verify(metrics).inventoryReconciled(1, 2);
        verify(metrics, never()).inventoryReconciliationFailed();
    }

    @Test
    @SuppressWarnings("unchecked")
    void failureAfterOneReconciliationBatchPublishesNothingThenRecovers() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ShopBusinessMetrics metrics = mock(ShopBusinessMetrics.class);
        when(jdbc.query(startsWith("select sku_keys.sku_id"), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of(new InventoryReconciliationService.Difference(1, 5, 5)))
                .thenThrow(new DataAccessResourceFailureException("later batch failed"))
                .thenReturn(List.<InventoryReconciliationService.Difference>of(),
                        List.<InventoryReconciliationService.Difference>of());
        InventoryReconciliationService service =
                new InventoryReconciliationService(jdbc, metrics, transactionManager());

        service.reconcile();
        verify(metrics).inventoryReconciliationFailed();
        verify(metrics, never()).inventoryReconciled(anyLong(), anyLong());

        service.reconcile();
        verify(metrics).inventoryReconciled(0, 0);
        verify(metrics, times(1)).inventoryReconciliationFailed();
    }

    private PlatformTransactionManager transactionManager() {
        PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
        TransactionStatus transaction = mock(TransactionStatus.class);
        when(transactionManager.getTransaction(any(TransactionDefinition.class))).thenReturn(transaction);
        return transactionManager;
    }
}
