package com.momyaz.audit.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.momyaz.audit.domain.AuditLog;
import com.momyaz.audit.repository.AuditLogRepository;
import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.common.api.PageResponse;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditLogService {

    private final AuditLogRepository auditLogRepository;
    private final ObjectMapper objectMapper;

    public AuditLogService(AuditLogRepository auditLogRepository, ObjectMapper objectMapper) {
        this.auditLogRepository = auditLogRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void record(UserPrincipal actor, String action, String targetType, UUID targetId, Map<String, Object> details) {
        AuditLog log = new AuditLog();
        if (actor != null) {
            log.setActorId(actor.getId());
            log.setActorEmail(actor.getEmail());
            log.setActorRole(actor.getRole().name());
        }
        log.setAction(action);
        log.setTargetType(targetType);
        log.setTargetId(targetId);
        if (details != null && !details.isEmpty()) {
            try {
                log.setDetailsJson(objectMapper.writeValueAsString(details));
            } catch (Exception ignored) {
            }
        }
        auditLogRepository.save(log);
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditLogResponse> list(String action, UUID actorId, Pageable pageable) {
        Page<AuditLog> page;
        if (actorId != null) {
            page = auditLogRepository.findByActorId(actorId, pageable);
        } else if (action != null && !action.isBlank()) {
            page = auditLogRepository.findByActionIgnoreCase(action.trim(), pageable);
        } else {
            page = auditLogRepository.findAll(pageable);
        }
        return PageResponse.from(page.map(AuditLogResponse::from));
    }

    public record AuditLogResponse(
            UUID id,
            UUID actorId,
            String actorEmail,
            String actorRole,
            String action,
            String targetType,
            UUID targetId,
            String detailsJson,
            Instant createdAt
    ) {
        public static AuditLogResponse from(AuditLog l) {
            return new AuditLogResponse(
                    l.getId(), l.getActorId(), l.getActorEmail(), l.getActorRole(),
                    l.getAction(), l.getTargetType(), l.getTargetId(), l.getDetailsJson(), l.getCreatedAt()
            );
        }
    }
}
