package com.sreai.shop.order.service;

import com.sreai.shop.order.repository.ShopOrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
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

    public OrderExpiryService(ShopOrderRepository orderRepository,
                              OrderExpiryTransactionService transactionService) {
        this.orderRepository = orderRepository;
        this.transactionService = transactionService;
    }

    @Scheduled(fixedDelayString = "${shop.order.expiry-scan-ms:30000}",
            initialDelayString = "${shop.order.expiry-scan-initial-ms:30000}")
    public void scan() {
        List<Long> ids = orderRepository.findExpiredPendingIds(
                LocalDateTime.now(ZoneOffset.UTC), PageRequest.of(0, 50));
        for (Long id : ids) {
            try {
                transactionService.expireOne(id);
            } catch (RuntimeException ex) {
                log.warn("Could not expire pending order {}: {}", id, ex.getMessage());
            }
        }
    }

}
