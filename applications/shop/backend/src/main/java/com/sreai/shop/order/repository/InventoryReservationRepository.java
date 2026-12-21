package com.sreai.shop.order.repository;

import com.sreai.shop.order.domain.InventoryReservation;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface InventoryReservationRepository extends JpaRepository<InventoryReservation, Long> {

    List<InventoryReservation> findAllByOrderIdOrderBySkuIdAsc(Long orderId);

    @Query("""
            select reservation from InventoryReservation reservation
            where reservation.order.id = :orderId
            order by reservation.skuId asc
            """)
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<InventoryReservation> findAllForUpdateByOrderIdOrderBySkuIdAsc(@Param("orderId") Long orderId);
}
