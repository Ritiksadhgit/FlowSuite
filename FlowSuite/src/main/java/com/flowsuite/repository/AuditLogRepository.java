package com.flowsuite.repository;

import com.flowsuite.entity.AuditLog;
import com.flowsuite.enums.AuditAction;
import com.flowsuite.enums.AuditEntityType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    Optional<AuditLog> findByIdAndOrganizationId(Long id, Long organizationId);

    @Query("""
            SELECT a FROM AuditLog a
            WHERE a.organizationId = :organizationId
              AND (:action IS NULL OR a.action = :action)
              AND (:userId IS NULL OR a.userId = :userId)
              AND (:entityType IS NULL OR a.entityType = :entityType)
              AND (:fromTime IS NULL OR a.createdAt >= :fromTime)
              AND (:toTime IS NULL OR a.createdAt <= :toTime)
            """)
    Page<AuditLog> findAllByOrganizationIdWithFilters(
            @Param("organizationId") Long organizationId,
            @Param("action") AuditAction action,
            @Param("userId") Long userId,
            @Param("entityType") AuditEntityType entityType,
            @Param("fromTime") Instant fromTime,
            @Param("toTime") Instant toTime,
            Pageable pageable
    );
}
