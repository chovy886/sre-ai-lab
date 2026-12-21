package com.sreai.shop.cart.repository;

import com.sreai.shop.cart.domain.CartItem;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CartItemRepository extends JpaRepository<CartItem, Long> {

    @Query("""
            select item from CartItem item
            join fetch item.sku sku
            join fetch sku.product product
            where item.customer.id = :customerId
            order by item.updatedAt desc, item.id desc
            """)
    List<CartItem> findAllDetailedByCustomerId(@Param("customerId") Long customerId);

    @Query("""
            select item from CartItem item
            join fetch item.sku sku
            join fetch sku.product product
            where item.customer.id = :customerId and sku.id = :skuId
            """)
    Optional<CartItem> findDetailedByCustomerIdAndSkuId(@Param("customerId") Long customerId,
                                                        @Param("skuId") Long skuId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select item from CartItem item
            join fetch item.sku sku
            join fetch sku.product product
            where item.customer.id = :customerId and sku.id = :skuId
            """)
    Optional<CartItem> findForUpdate(@Param("customerId") Long customerId, @Param("skuId") Long skuId);
}
