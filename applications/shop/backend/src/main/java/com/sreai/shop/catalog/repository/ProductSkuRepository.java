package com.sreai.shop.catalog.repository;

import com.sreai.shop.catalog.domain.ProductSku;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface ProductSkuRepository extends JpaRepository<ProductSku, Long> {

    List<ProductSku> findBySkuCodeIn(Collection<String> skuCodes);
}
