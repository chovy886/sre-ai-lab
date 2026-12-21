package com.sreai.shop.audit.service;

import com.sreai.shop.audit.domain.AuditEvent;
import com.sreai.shop.audit.repository.AuditEventRepository;
import com.sreai.shop.audit.web.AuditDtos.AuditEventResponse;
import com.sreai.shop.audit.web.AuditDtos.AuditPageResponse;
import com.sreai.shop.common.web.ApiException;
import com.sreai.shop.common.web.RequestIdFilter;
import org.slf4j.MDC;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.ZoneOffset;
import java.util.Locale;

@Service
public class AuditService {

    private final AuditEventRepository auditEventRepository;

    public AuditService(AuditEventRepository auditEventRepository) {
        this.auditEventRepository = auditEventRepository;
    }

    public void record(String actorRole, String actorId, String action, String targetType,
                       Long targetId, String changeSummary) {
        auditEventRepository.save(new AuditEvent(
                truncate(actorRole, 20),
                truncate(actorId, 80),
                truncate(action, 60),
                truncate(targetType, 30),
                targetId,
                truncate(MDC.get(RequestIdFilter.MDC_KEY), 80),
                truncate(changeSummary, 1000)));
    }

    @Transactional(readOnly = true)
    public AuditPageResponse list(String action, String targetType, Long targetId, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw ApiException.badRequest("INVALID_PAGE", "page 不能小于 0，size 必须在 1 到 100 之间");
        }
        Specification<AuditEvent> specification = (root, query, builder) -> builder.conjunction();
        if (StringUtils.hasText(action)) {
            String normalizedAction = action.trim().toUpperCase(Locale.ROOT);
            specification = specification.and(
                    (root, query, builder) -> builder.equal(root.get("action"), normalizedAction));
        }
        if (StringUtils.hasText(targetType)) {
            String normalizedType = targetType.trim().toUpperCase(Locale.ROOT);
            specification = specification.and(
                    (root, query, builder) -> builder.equal(root.get("targetType"), normalizedType));
        }
        if (targetId != null) {
            specification = specification.and(
                    (root, query, builder) -> builder.equal(root.get("targetId"), targetId));
        }
        PageRequest pageable = PageRequest.of(
                page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        Page<AuditEvent> events = auditEventRepository.findAll(specification, pageable);
        return new AuditPageResponse(
                events.getContent().stream().map(this::toResponse).toList(),
                events.getNumber(),
                events.getSize(),
                events.getTotalElements(),
                events.getTotalPages());
    }

    private AuditEventResponse toResponse(AuditEvent event) {
        return new AuditEventResponse(
                event.getId(),
                event.getActorRole(),
                event.getActorId(),
                event.getAction(),
                event.getTargetType(),
                event.getTargetId(),
                event.getRequestId(),
                event.getChangeSummary(),
                event.getCreatedAt().toInstant(ZoneOffset.UTC));
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
