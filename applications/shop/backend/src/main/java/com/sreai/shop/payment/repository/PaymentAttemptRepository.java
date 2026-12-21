package com.sreai.shop.payment.repository;

import com.sreai.shop.payment.domain.PaymentAttempt;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PaymentAttemptRepository extends JpaRepository<PaymentAttempt, Long> {

    Optional<PaymentAttempt> findByCustomerIdAndIdempotencyKey(Long customerId, String idempotencyKey);
}
