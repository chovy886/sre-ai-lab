package com.sreai.shop.order.repository;

import com.sreai.shop.order.domain.ShopOrder;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ShopOrderRepository extends JpaRepository<ShopOrder, Long> {

    @EntityGraph(attributePaths = "items")
    @Query("select distinct o from ShopOrder o where o.id = :id and o.customer.id = :customerId")
    Optional<ShopOrder> findDetailByIdAndCustomerId(@Param("id") Long id, @Param("customerId") Long customerId);

    Page<ShopOrder> findByCustomerIdOrderByCreatedAtDescIdDesc(Long customerId, Pageable pageable);

    Page<ShopOrder> findAllByOrderByCreatedAtDescIdDesc(Pageable pageable);

    @EntityGraph(attributePaths = "items")
    Optional<ShopOrder> findDetailById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from ShopOrder o where o.id = :id and o.customer.id = :customerId")
    Optional<ShopOrder> findForUpdateByIdAndCustomerId(@Param("id") Long id, @Param("customerId") Long customerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from ShopOrder o where o.id = :id")
    Optional<ShopOrder> findForUpdateById(@Param("id") Long id);

    @Query("""
            select o.id
            from ShopOrder o
            where o.status = com.sreai.shop.order.domain.OrderStatus.PENDING_PAYMENT
              and o.expiresAt <= :now
            order by o.expiresAt asc, o.id asc
            """)
    List<Long> findExpiredPendingIds(@Param("now") java.time.LocalDateTime now, Pageable pageable);
}
