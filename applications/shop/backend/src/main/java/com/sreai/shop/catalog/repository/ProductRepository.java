package com.sreai.shop.catalog.repository;

import com.sreai.shop.catalog.domain.Product;
import com.sreai.shop.catalog.domain.ProductStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ProductRepository extends JpaRepository<Product, Long> {

    boolean existsBySlug(String slug);

    @Query("""
            select distinct p from Product p
            join fetch p.category
            left join fetch p.skus
            where p.id = :id
            """)
    Optional<Product> findDetailById(@Param("id") Long id);

    @Query("""
            select distinct p from Product p
            join fetch p.category
            left join fetch p.skus
            order by p.createdAt desc, p.id desc
            """)
    List<Product> findAllWithDetails();

    @Query("""
            select distinct p from Product p
            join fetch p.category c
            left join fetch p.skus
            where p.status = :status
            order by p.publishedAt desc, p.id desc
            """)
    List<Product> findWithDetailsByStatus(@Param("status") ProductStatus status);

    @Query("""
            select distinct p from Product p
            join fetch p.category c
            left join fetch p.skus
            where p.status = :status and c.slug = :categorySlug
            order by p.publishedAt desc, p.id desc
            """)
    List<Product> findWithDetailsByStatusAndCategorySlug(@Param("status") ProductStatus status,
                                                         @Param("categorySlug") String categorySlug);

    @Query("""
            select distinct p from Product p
            join fetch p.category
            left join fetch p.skus
            where p.slug = :slug and p.status = :status
            """)
    Optional<Product> findDetailBySlugAndStatus(@Param("slug") String slug, @Param("status") ProductStatus status);
}
