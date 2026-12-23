package com.sreai.shop.order.service;

import com.sreai.shop.order.repository.ShopOrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

@Service
public class OrderExpiryService {

    private static final Logger log = LoggerFactory.getLogger(OrderExpiryService.class);

    private final ShopOrderRepository orderRepository;
    private final OrderExpiryTransactionService transactionService;
    private final JdbcTemplate jdbcTemplate;
    private final ShopBusinessMetrics metrics;

    public OrderExpiryService(ShopOrderRepository orderRepository,
                              OrderExpiryTransactionService transactionService,
                              JdbcTemplate jdbcTemplate, ShopBusinessMetrics metrics) {
        this.orderRepository = orderRepository;
        this.transactionService = transactionService;
        this.jdbcTemplate = jdbcTemplate;
        this.metrics = metrics;
    }

    @Scheduled(fixedDelayString = "${shop.order.expiry-scan-ms:30000}",
            initialDelayString = "${shop.order.expiry-scan-initial-ms:30000}")
    public void scan() {
        List<Long> ids;
        try {
            ids = orderRepository.findExpiredPendingIds(
                    LocalDateTime.now(ZoneOffset.UTC), PageRequest.of(0, 50));
        } catch (RuntimeException ex) {
            metrics.expiryScanFailed();
            log.warn("Could not query overdue orders: {}", ex.getClass().getSimpleName());
            return;
        }
        boolean complete = true;
        for (Long id : ids) {
            try {
                transactionService.expireOne(id);
            } catch (RuntimeException ex) {
                complete = false;
                metrics.expiryScanFailed();
                log.warn("Could not expire one pending order: {}", ex.getClass().getSimpleName());
            }
        }
        if (!complete) {
            return;
        }
        try {
            Long overdue = jdbcTemplate.queryForObject(
                    "select count(*) from shop_order where status = 'PENDING_PAYMENT' and expires_at <= ?",
                    Long.class, LocalDateTime.now(ZoneOffset.UTC));
            metrics.expiryScanSucceeded(overdue == null ? 0L : overdue);
        } catch (RuntimeException ex) {
            metrics.expiryScanFailed();
            log.warn("Could not measure remaining overdue orders: {}", ex.getClass().getSimpleName());
        }
    }

}
