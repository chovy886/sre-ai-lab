package com.sreai.shop.inventory.repository;

import com.sreai.shop.inventory.domain.InventoryStock;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface InventoryStockRepository extends JpaRepository<InventoryStock, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select stock from InventoryStock stock where stock.skuId = :skuId")
    Optional<InventoryStock> findForUpdate(@Param("skuId") Long skuId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select stock from InventoryStock stock where stock.skuId in :skuIds order by stock.skuId")
    List<InventoryStock> findAllForUpdateBySkuIdIn(@Param("skuIds") Set<Long> skuIds);
}
