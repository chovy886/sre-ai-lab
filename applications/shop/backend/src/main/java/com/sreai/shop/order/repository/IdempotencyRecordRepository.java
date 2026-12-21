package com.sreai.shop.order.repository;

import com.sreai.shop.order.domain.IdempotencyRecord;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface IdempotencyRecordRepository extends JpaRepository<IdempotencyRecord, Long> {

    Optional<IdempotencyRecord> findByActorScopeAndActorIdAndOperationAndIdempotencyKey(
            String actorScope, String actorId, String operation, String idempotencyKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select record from IdempotencyRecord record
            where record.actorScope = :actorScope
              and record.actorId = :actorId
              and record.operation = :operation
              and record.idempotencyKey = :idempotencyKey
            """)
    Optional<IdempotencyRecord> findForUpdate(
            @Param("actorScope") String actorScope,
            @Param("actorId") String actorId,
            @Param("operation") String operation,
            @Param("idempotencyKey") String idempotencyKey);
}
