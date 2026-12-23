package com.flowsuite.entity;

import com.flowsuite.enums.AuditEntityType;
import com.flowsuite.enums.NotificationStatus;
import com.flowsuite.enums.NotificationType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(
        name = "notifications",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_notif_org_recipient_dedup",
                        columnNames = {"organization_id", "recipient_user_id", "deduplication_key"}
                )
        },
        indexes = {
                @Index(name = "idx_notif_org_recipient_created", columnList = "organization_id, recipient_user_id, created_at"),
                @Index(name = "idx_notif_org_recipient_status", columnList = "organization_id, recipient_user_id, status")
        }
)
public class Notification extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "organization_id", nullable = false)
    private Long organizationId;

    @Column(name = "recipient_user_id", nullable = false)
    private Long recipientUserId;

    @Column(nullable = false, length = 180)
    private String title;

    @Column(nullable = false, length = 600)
    private String message;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 50)
    private NotificationType type;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private NotificationStatus status = NotificationStatus.UNREAD;

    @Enumerated(EnumType.STRING)
    @Column(name = "related_entity_type", length = 40)
    private AuditEntityType relatedEntityType;

    @Column(name = "related_entity_id")
    private Long relatedEntityId;

    @Column(name = "deduplication_key", length = 160)
    private String deduplicationKey;

    @Column(name = "read_at")
    private Instant readAt;

    public boolean isRead() {
        return status == NotificationStatus.READ;
    }
}
