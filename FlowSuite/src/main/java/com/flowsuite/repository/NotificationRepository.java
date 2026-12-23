package com.flowsuite.repository;

import com.flowsuite.entity.Notification;
import com.flowsuite.enums.NotificationStatus;
import com.flowsuite.enums.NotificationType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    @Query("""
            SELECT n FROM Notification n
            WHERE n.organizationId = :organizationId
              AND n.recipientUserId = :recipientUserId
              AND (:status IS NULL OR n.status = :status)
              AND (:type IS NULL OR n.type = :type)
            """)
    Page<Notification> findAllByOrganizationIdAndRecipientUserIdWithFilters(
            @Param("organizationId") Long organizationId,
            @Param("recipientUserId") Long recipientUserId,
            @Param("status") NotificationStatus status,
            @Param("type") NotificationType type,
            Pageable pageable
    );

    Optional<Notification> findByIdAndOrganizationIdAndRecipientUserId(
            Long id,
            Long organizationId,
            Long recipientUserId
    );

    long countByOrganizationIdAndRecipientUserIdAndStatus(
            Long organizationId,
            Long recipientUserId,
            NotificationStatus status
    );

    boolean existsByOrganizationIdAndRecipientUserIdAndDeduplicationKey(
            Long organizationId,
            Long recipientUserId,
            String deduplicationKey
    );

    @Modifying
    @Query("""
            UPDATE Notification n
            SET n.status = com.flowsuite.enums.NotificationStatus.READ,
                n.readAt = :readAt,
                n.updatedAt = :readAt
            WHERE n.organizationId = :organizationId
              AND n.recipientUserId = :recipientUserId
              AND n.status = com.flowsuite.enums.NotificationStatus.UNREAD
            """)
    int markAllAsRead(
            @Param("organizationId") Long organizationId,
            @Param("recipientUserId") Long recipientUserId,
            @Param("readAt") Instant readAt
    );
}
