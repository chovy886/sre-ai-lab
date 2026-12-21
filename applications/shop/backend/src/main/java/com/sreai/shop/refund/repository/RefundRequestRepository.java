package com.sreai.shop.refund.repository;

import com.sreai.shop.refund.domain.RefundRequest;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface RefundRequestRepository extends JpaRepository<RefundRequest, Long> {

    @Query("select refund from RefundRequest refund where refund.order.id = :orderId")
    Optional<RefundRequest> findByOrderId(@Param("orderId") Long orderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select refund from RefundRequest refund where refund.order.id = :orderId")
    Optional<RefundRequest> findByOrderIdForUpdate(@Param("orderId") Long orderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select refund from RefundRequest refund where refund.id = :id")
    Optional<RefundRequest> findForUpdateById(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select refund from RefundRequest refund
            where refund.id = :id and refund.order.customer.id = :customerId
            """)
    Optional<RefundRequest> findForUpdateByIdAndCustomerId(@Param("id") Long id,
                                                           @Param("customerId") Long customerId);

    @Query("select refund.order.id from RefundRequest refund where refund.id = :id")
    Optional<Long> findOrderIdById(@Param("id") Long id);

    Page<RefundRequest> findAllByOrderByRequestedAtDescIdDesc(Pageable pageable);
}
