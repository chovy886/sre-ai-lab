package com.sreai.shop.fulfillment.repository;

import com.sreai.shop.fulfillment.domain.Shipment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface ShipmentRepository extends JpaRepository<Shipment, Long> {

    @Query("select shipment from Shipment shipment where shipment.order.id = :orderId")
    Optional<Shipment> findByOrderId(@Param("orderId") Long orderId);
}
