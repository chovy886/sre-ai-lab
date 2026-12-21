package com.sreai.shop.audit.web;

import java.time.Instant;
import java.util.List;

public final class AuditDtos {

    private AuditDtos() {
    }

    public record AuditEventResponse(
            long id,
            String actorRole,
            String actorId,
            String action,
            String targetType,
            long targetId,
            String requestId,
            String changeSummary,
            Instant createdAt) {
    }

    public record AuditPageResponse(
            List<AuditEventResponse> items,
            int page,
            int size,
            long totalElements,
            int totalPages) {
    }
}
