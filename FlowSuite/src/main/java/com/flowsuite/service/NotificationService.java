package com.flowsuite.service;

import com.flowsuite.dto.MarkAllReadResponse;
import com.flowsuite.dto.NotificationPreferenceResponse;
import com.flowsuite.dto.NotificationResponse;
import com.flowsuite.dto.PagedResponse;
import com.flowsuite.dto.UnreadCountResponse;
import com.flowsuite.dto.UpdateNotificationPreferencesRequest;
import com.flowsuite.entity.Notification;
import com.flowsuite.entity.NotificationPreference;
import com.flowsuite.entity.User;
import com.flowsuite.enums.AuditEntityType;
import com.flowsuite.enums.NotificationStatus;
import com.flowsuite.enums.NotificationType;
import com.flowsuite.enums.Role;
import com.flowsuite.exception.ResourceNotFoundException;
import com.flowsuite.repository.NotificationPreferenceRepository;
import com.flowsuite.repository.NotificationRepository;
import com.flowsuite.repository.UserRepository;
import com.flowsuite.security.TenantContext;
import com.flowsuite.util.SortValidationUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private static final int MAX_TITLE_LENGTH = 180;
    private static final int MAX_MESSAGE_LENGTH = 600;
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id", "createdAt", "status", "type", "title"
    );

    private final NotificationRepository notificationRepository;
    private final NotificationPreferenceRepository preferenceRepository;
    private final UserRepository userRepository;
    private final EmailService emailService;
    private final EmailTemplateService emailTemplateService;

    @Transactional(readOnly = true)
    public PagedResponse<NotificationResponse> getNotifications(
            NotificationStatus status,
            NotificationType type,
            Pageable pageable
    ) {
        SortValidationUtil.validateSort(pageable, ALLOWED_SORT_FIELDS);
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Long currentUserId = TenantContext.getCurrentUserId();

        Page<Notification> page = notificationRepository.findAllByOrganizationIdAndRecipientUserIdWithFilters(
                organizationId,
                currentUserId,
                status,
                type,
                pageable
        );
        return PagedResponse.from(page.map(NotificationResponse::from));
    }

    @Transactional(readOnly = true)
    public UnreadCountResponse getUnreadCount() {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Long currentUserId = TenantContext.getCurrentUserId();
        long unread = notificationRepository.countByOrganizationIdAndRecipientUserIdAndStatus(
                organizationId,
                currentUserId,
                NotificationStatus.UNREAD
        );
        return new UnreadCountResponse(unread);
    }

    @Transactional
    public NotificationResponse markAsRead(Long notificationId) {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Long currentUserId = TenantContext.getCurrentUserId();

        Notification notification = notificationRepository
                .findByIdAndOrganizationIdAndRecipientUserId(notificationId, organizationId, currentUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Notification not found"));

        if (notification.getStatus() != NotificationStatus.READ) {
            notification.setStatus(NotificationStatus.READ);
            notification.setReadAt(Instant.now());
            notification = notificationRepository.save(notification);
        }
        return NotificationResponse.from(notification);
    }

    @Transactional
    public MarkAllReadResponse markAllAsRead() {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Long currentUserId = TenantContext.getCurrentUserId();
        int updated = notificationRepository.markAllAsRead(organizationId, currentUserId, Instant.now());
        return new MarkAllReadResponse(updated);
    }

    @Transactional
    public void deleteNotification(Long notificationId) {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Long currentUserId = TenantContext.getCurrentUserId();

        Notification notification = notificationRepository
                .findByIdAndOrganizationIdAndRecipientUserId(notificationId, organizationId, currentUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Notification not found"));

        notificationRepository.delete(notification);
    }

    @Transactional
    public NotificationPreferenceResponse getPreferences() {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Long currentUserId = TenantContext.getCurrentUserId();
        NotificationPreference preference = getOrCreatePreference(organizationId, currentUserId);
        return NotificationPreferenceResponse.from(preference);
    }

    @Transactional
    public NotificationPreferenceResponse updatePreferences(UpdateNotificationPreferencesRequest request) {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Long currentUserId = TenantContext.getCurrentUserId();

        NotificationPreference preference = getOrCreatePreference(organizationId, currentUserId);
        if (request.inAppEnabled() != null) {
            preference.setInAppEnabled(request.inAppEnabled());
        }
        if (request.emailEnabled() != null) {
            preference.setEmailEnabled(request.emailEnabled());
        }
        if (request.teamNotificationsEnabled() != null) {
            preference.setTeamNotificationsEnabled(request.teamNotificationsEnabled());
        }
        if (request.projectNotificationsEnabled() != null) {
            preference.setProjectNotificationsEnabled(request.projectNotificationsEnabled());
        }
        if (request.taskNotificationsEnabled() != null) {
            preference.setTaskNotificationsEnabled(request.taskNotificationsEnabled());
        }
        if (request.billingNotificationsEnabled() != null) {
            preference.setBillingNotificationsEnabled(request.billingNotificationsEnabled());
        }

        NotificationPreference saved = preferenceRepository.save(preference);
        return NotificationPreferenceResponse.from(saved);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void notifyWelcomeOnRegistration(
            Long organizationId,
            Long userId,
            String email,
            String fullName,
            String organizationName
    ) {
        executeSafely("notifyWelcomeOnRegistration", () -> {
            saveNotification(
                    organizationId,
                    userId,
                    "Welcome to " + organizationName,
                    "Your FlowSuite workspace '" + organizationName + "' is ready to use.",
                    NotificationType.WELCOME,
                    AuditEntityType.ORGANIZATION,
                    organizationId,
                    "welcome:" + userId
            );
            emailService.sendEmailAsync(
                    email,
                    emailTemplateService.welcomeEmail(fullName, organizationName),
                    "welcome:" + organizationId + ":" + userId
            );
        });
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void notifyPasswordResetRequested(
            Long organizationId,
            Long userId,
            String email,
            String fullName,
            String rawResetToken
    ) {
        executeSafely("notifyPasswordResetRequested", () -> {
            NotificationPreference pref = getEffectivePreference(organizationId, userId);
            if (pref.isInAppEnabled()) {
                saveNotification(
                        organizationId,
                        userId,
                        "Password reset requested",
                        "A password reset was requested for your account. Ignore this alert if it was you.",
                        NotificationType.PASSWORD_RESET_REQUESTED,
                        AuditEntityType.USER,
                        userId,
                        null
                );
            }
            // Transactional security email is sent even if non-critical emails are muted.
            emailService.sendEmailAsync(
                    email,
                    emailTemplateService.passwordResetEmail(fullName, rawResetToken),
                    null
            );
        });
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void notifyTeamInvitationCreated(
            Long organizationId,
            String organizationName,
            Long invitationId,
            String inviteeEmail,
            Role role,
            String inviterName,
            String rawInviteToken,
            Long inviterUserId
    ) {
        executeSafely("notifyTeamInvitationCreated", () -> {
            emailService.sendEmailAsync(
                    inviteeEmail,
                    emailTemplateService.teamInvitationEmail(
                            organizationName,
                            inviterName,
                            role.name(),
                            rawInviteToken
                    ),
                    "invite-created:" + organizationId + ":" + invitationId
            );

            List<User> recipients = findActiveAdminsAndOwners(organizationId);
            for (User recipient : recipients) {
                if (recipients.size() > 1 && recipient.getId().equals(inviterUserId)) {
                    continue;
                }
                NotificationPreference pref = getEffectivePreference(organizationId, recipient.getId());
                if (pref.isInAppEnabled() && pref.isTeamNotificationsEnabled()) {
                    saveNotification(
                            organizationId,
                            recipient.getId(),
                            "Team invitation sent",
                            inviterName + " invited " + inviteeEmail + " as " + role.name() + ".",
                            NotificationType.TEAM_INVITATION_CREATED,
                            AuditEntityType.TEAM_INVITATION,
                            invitationId,
                            "invite-created:" + invitationId + ":" + recipient.getId()
                    );
                }
            }
        });
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void notifyTeamInvitationAccepted(
            Long organizationId,
            String organizationName,
            Long invitationId,
            Long newUserId,
            String newUserEmail,
            String newUserName,
            Role role,
            Long inviterUserId
    ) {
        executeSafely("notifyTeamInvitationAccepted", () -> {
            saveNotification(
                    organizationId,
                    newUserId,
                    "Welcome to " + organizationName,
                    "Your team invitation to '" + organizationName + "' was accepted with role " + role.name() + ".",
                    NotificationType.WELCOME,
                    AuditEntityType.ORGANIZATION,
                    organizationId,
                    "invite-welcome:" + invitationId
            );
            emailService.sendEmailAsync(
                    newUserEmail,
                    emailTemplateService.welcomeEmail(newUserName, organizationName),
                    "invite-welcome:" + invitationId + ":" + newUserId
            );

            Map<Long, User> managersById = new LinkedHashMap<>();
            if (inviterUserId != null) {
                userRepository.findByIdAndOrganizationId(inviterUserId, organizationId)
                        .filter(User::isActive)
                        .ifPresent(u -> managersById.put(u.getId(), u));
            }
            for (User admin : findActiveAdminsAndOwners(organizationId)) {
                managersById.putIfAbsent(admin.getId(), admin);
            }
            managersById.remove(newUserId);

            for (User recipient : managersById.values()) {
                NotificationPreference pref = getEffectivePreference(organizationId, recipient.getId());
                if (pref.isInAppEnabled() && pref.isTeamNotificationsEnabled()) {
                    saveNotification(
                            organizationId,
                            recipient.getId(),
                            "Invitation accepted",
                            newUserName + " (" + newUserEmail + ") joined the workspace as " + role.name() + ".",
                            NotificationType.TEAM_INVITATION_ACCEPTED,
                            AuditEntityType.TEAM_INVITATION,
                            invitationId,
                            "invite-accepted:" + invitationId + ":" + recipient.getId()
                    );
                }
            }

            User inviter = inviterUserId != null ? managersById.get(inviterUserId) : null;
            if (inviter != null) {
                NotificationPreference inviterPref = getEffectivePreference(organizationId, inviter.getId());
                if (inviterPref.isEmailEnabled() && inviterPref.isTeamNotificationsEnabled()) {
                    emailService.sendEmailAsync(
                            inviter.getEmail(),
                            emailTemplateService.teamInvitationAcceptedEmail(
                                    inviter.getFullName(),
                                    newUserName,
                                    newUserEmail,
                                    role.name(),
                                    organizationName
                            ),
                            "invite-accepted-email:" + invitationId + ":" + inviter.getId()
                    );
                }
            }
        });
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void notifyTaskAssigned(
            Long organizationId,
            Long taskId,
            String taskTitle,
            String projectCode,
            String projectName,
            String priority,
            String dueDate,
            Long assigneeUserId,
            String assigneeEmail,
            String assigneeName
    ) {
        if (assigneeUserId == null) {
            return;
        }
        executeSafely("notifyTaskAssigned", () -> {
            NotificationPreference pref = getEffectivePreference(organizationId, assigneeUserId);
            if (pref.isInAppEnabled() && pref.isTaskNotificationsEnabled()) {
                saveNotification(
                        organizationId,
                        assigneeUserId,
                        "Task assigned: " + taskTitle,
                        "You were assigned task '" + taskTitle + "' in project '" + projectName + "' (" + projectCode + ").",
                        NotificationType.TASK_ASSIGNED,
                        AuditEntityType.TASK,
                        taskId,
                        null
                );
            }
            if (pref.isEmailEnabled() && pref.isTaskNotificationsEnabled()) {
                emailService.sendEmailAsync(
                        assigneeEmail,
                        emailTemplateService.taskAssignedEmail(
                                assigneeName,
                                taskTitle,
                                projectCode,
                                projectName,
                                priority,
                                dueDate
                        ),
                        null
                );
            }
        });
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void notifyTaskStatusUpdated(
            Long organizationId,
            Long taskId,
            String taskTitle,
            String projectCode,
            String newStatus,
            Long actorUserId,
            Long createdByUserId,
            Long assigneeUserId
    ) {
        executeSafely("notifyTaskStatusUpdated", () -> {
            Map<Long, User> recipients = new LinkedHashMap<>();
            if (createdByUserId != null && !createdByUserId.equals(actorUserId)) {
                userRepository.findByIdAndOrganizationId(createdByUserId, organizationId)
                        .filter(User::isActive)
                        .ifPresent(u -> recipients.put(u.getId(), u));
            }
            if (assigneeUserId != null && !assigneeUserId.equals(actorUserId)) {
                userRepository.findByIdAndOrganizationId(assigneeUserId, organizationId)
                        .filter(User::isActive)
                        .ifPresent(u -> recipients.putIfAbsent(u.getId(), u));
            }

            for (User recipient : recipients.values()) {
                NotificationPreference pref = getEffectivePreference(organizationId, recipient.getId());
                if (pref.isInAppEnabled() && pref.isTaskNotificationsEnabled()) {
                    saveNotification(
                            organizationId,
                            recipient.getId(),
                            "Task status updated: " + taskTitle,
                            "Task '" + taskTitle + "' (" + projectCode + ") moved to status " + newStatus + ".",
                            NotificationType.TASK_STATUS_UPDATED,
                            AuditEntityType.TASK,
                            taskId,
                            null
                    );
                }
                if (pref.isEmailEnabled() && pref.isTaskNotificationsEnabled()) {
                    emailService.sendEmailAsync(
                            recipient.getEmail(),
                            emailTemplateService.taskStatusUpdatedEmail(
                                    recipient.getFullName(),
                                    taskTitle,
                                    newStatus,
                                    projectCode
                            ),
                            null
                    );
                }
            }
        });
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void notifyProjectEvent(
            Long organizationId,
            Long projectId,
            String projectName,
            String projectCode,
            String status,
            NotificationType notificationType,
            String summary,
            Long actorUserId
    ) {
        executeSafely("notifyProjectEvent", () -> {
            List<User> recipients = userRepository.findAllByOrganizationId(organizationId).stream()
                    .filter(User::isActive)
                    .filter(user -> actorUserId == null || !user.getId().equals(actorUserId))
                    .toList();

            String title = notificationType == NotificationType.PROJECT_CREATED
                    ? "New project created: " + projectName
                    : "Project updated: " + projectName;

            for (User recipient : recipients) {
                NotificationPreference pref = getEffectivePreference(organizationId, recipient.getId());
                if (pref.isInAppEnabled() && pref.isProjectNotificationsEnabled()) {
                    saveNotification(
                            organizationId,
                            recipient.getId(),
                            title,
                            summary,
                            notificationType,
                            AuditEntityType.PROJECT,
                            projectId,
                            null
                    );
                }
                if (pref.isEmailEnabled() && pref.isProjectNotificationsEnabled()) {
                    emailService.sendEmailAsync(
                            recipient.getEmail(),
                            emailTemplateService.projectUpdateEmail(
                                    recipient.getFullName(),
                                    projectName,
                                    projectCode,
                                    summary,
                                    status
                            ),
                            null
                    );
                }
            }
        });
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void notifyBillingEvent(
            Long organizationId,
            String organizationName,
            Long entityId,
            AuditEntityType entityType,
            NotificationType notificationType,
            String title,
            String summary,
            String baseDeduplicationKey
    ) {
        executeSafely("notifyBillingEvent", () -> {
            List<User> billingContacts = findActiveAdminsAndOwners(organizationId);
            for (User recipient : billingContacts) {
                NotificationPreference pref = getEffectivePreference(organizationId, recipient.getId());
                String inAppDedup = StringUtils.hasText(baseDeduplicationKey)
                        ? baseDeduplicationKey + ":u:" + recipient.getId()
                        : null;
                String emailDedup = StringUtils.hasText(baseDeduplicationKey)
                        ? "mail:" + baseDeduplicationKey + ":u:" + recipient.getId()
                        : null;

                if (pref.isInAppEnabled() && pref.isBillingNotificationsEnabled()) {
                    saveNotification(
                            organizationId,
                            recipient.getId(),
                            title,
                            summary,
                            notificationType,
                            entityType,
                            entityId,
                            inAppDedup
                    );
                }
                if (pref.isEmailEnabled() && pref.isBillingNotificationsEnabled()) {
                    emailService.sendEmailAsync(
                            recipient.getEmail(),
                            emailTemplateService.billingNotificationEmail(
                                    recipient.getFullName(),
                                    organizationName,
                                    title,
                                    summary
                            ),
                            emailDedup
                    );
                }
            }
        });
    }

    private NotificationPreference getOrCreatePreference(Long organizationId, Long userId) {
        return preferenceRepository.findByOrganizationIdAndUserId(organizationId, userId)
                .orElseGet(() -> preferenceRepository.save(NotificationPreference.defaultFor(organizationId, userId)));
    }

    private NotificationPreference getEffectivePreference(Long organizationId, Long userId) {
        return preferenceRepository.findByOrganizationIdAndUserId(organizationId, userId)
                .orElseGet(() -> NotificationPreference.defaultFor(organizationId, userId));
    }

    private List<User> findActiveAdminsAndOwners(Long organizationId) {
        return userRepository.findAllByOrganizationId(organizationId).stream()
                .filter(User::isActive)
                .filter(user -> user.getRole() == Role.OWNER || user.getRole() == Role.ADMIN)
                .toList();
    }

    private void saveNotification(
            Long organizationId,
            Long recipientUserId,
            String title,
            String message,
            NotificationType type,
            AuditEntityType relatedEntityType,
            Long relatedEntityId,
            String deduplicationKey
    ) {
        if (organizationId == null || recipientUserId == null || type == null) {
            return;
        }
        if (StringUtils.hasText(deduplicationKey)
                && notificationRepository.existsByOrganizationIdAndRecipientUserIdAndDeduplicationKey(
                organizationId, recipientUserId, deduplicationKey)) {
            log.info("Skipped duplicate in-app notification recipientUserId={} dedupKey={}",
                    recipientUserId, deduplicationKey);
            return;
        }

        try {
            Notification notification = Notification.builder()
                    .organizationId(organizationId)
                    .recipientUserId(recipientUserId)
                    .title(truncate(title, MAX_TITLE_LENGTH, "Notification"))
                    .message(truncate(message, MAX_MESSAGE_LENGTH, title))
                    .type(type)
                    .status(NotificationStatus.UNREAD)
                    .relatedEntityType(relatedEntityType)
                    .relatedEntityId(relatedEntityId)
                    .deduplicationKey(StringUtils.hasText(deduplicationKey) ? deduplicationKey.trim() : null)
                    .build();
            notificationRepository.save(notification);
        } catch (DataIntegrityViolationException duplicate) {
            log.info("Duplicate notification suppressed by unique key recipientUserId={} dedupKey={}",
                    recipientUserId, deduplicationKey);
        }
    }

    private void executeSafely(String operation, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException ex) {
            log.error("Notification dispatch failure during {}: {}", operation, ex.getMessage());
        }
    }

    private String truncate(String value, int maxLength, String fallback) {
        String source = StringUtils.hasText(value) ? value.trim() : fallback;
        return source.length() > maxLength ? source.substring(0, maxLength) : source;
    }
}
