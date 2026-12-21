package com.sreai.shop.order.repository;

import com.sreai.shop.order.domain.IdempotencyRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface IdempotencyRecordRepository extends JpaRepository<IdempotencyRecord, Long> {

    Optional<IdempotencyRecord> findByActorScopeAndActorIdAndOperationAndIdempotencyKey(
            String actorScope, String actorId, String operation, String idempotencyKey);
}
