package com.sreai.shop.catalog.repository;

import com.sreai.shop.catalog.domain.ProductSku;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProductSkuRepository extends JpaRepository<ProductSku, Long> {

    List<ProductSku> findBySkuCodeIn(Collection<String> skuCodes);

    @Query("""
            select sku from ProductSku sku
            join fetch sku.product product
            join fetch product.category
            where sku.id = :id
            """)
    Optional<ProductSku> findDetailById(@Param("id") Long id);

    @Query("""
            select sku from ProductSku sku
            join fetch sku.product product
            join fetch product.category
            where sku.id in :ids
            order by sku.id asc
            """)
    List<ProductSku> findAllDetailsByIdInOrderById(@Param("ids") Collection<Long> ids);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select sku from ProductSku sku
            join fetch sku.product product
            where sku.id in :ids
            order by sku.id asc
            """)
    List<ProductSku> findAllDetailsForUpdateByIdIn(@Param("ids") Collection<Long> ids);

    @Query("""
            select sku from ProductSku sku
            join fetch sku.product product
            order by product.id asc, sku.sortOrder asc, sku.id asc
            """)
    List<ProductSku> findAllWithProductOrderByProductId();
}
