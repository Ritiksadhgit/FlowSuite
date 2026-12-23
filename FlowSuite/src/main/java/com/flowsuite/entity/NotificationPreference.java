package com.flowsuite.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(
        name = "notification_preferences",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_notif_pref_org_user",
                        columnNames = {"organization_id", "user_id"}
                )
        }
)
public class NotificationPreference extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "organization_id", nullable = false)
    private Long organizationId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Builder.Default
    @Column(name = "in_app_enabled", nullable = false)
    private boolean inAppEnabled = true;

    @Builder.Default
    @Column(name = "email_enabled", nullable = false)
    private boolean emailEnabled = true;

    @Builder.Default
    @Column(name = "team_notifications_enabled", nullable = false)
    private boolean teamNotificationsEnabled = true;

    @Builder.Default
    @Column(name = "project_notifications_enabled", nullable = false)
    private boolean projectNotificationsEnabled = true;

    @Builder.Default
    @Column(name = "task_notifications_enabled", nullable = false)
    private boolean taskNotificationsEnabled = true;

    @Builder.Default
    @Column(name = "billing_notifications_enabled", nullable = false)
    private boolean billingNotificationsEnabled = true;

    public static NotificationPreference defaultFor(Long organizationId, Long userId) {
        return NotificationPreference.builder()
                .organizationId(organizationId)
                .userId(userId)
                .inAppEnabled(true)
                .emailEnabled(true)
                .teamNotificationsEnabled(true)
                .projectNotificationsEnabled(true)
                .taskNotificationsEnabled(true)
                .billingNotificationsEnabled(true)
                .build();
    }
}
