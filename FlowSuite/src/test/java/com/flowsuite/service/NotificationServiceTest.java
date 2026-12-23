package com.flowsuite.service;

import com.flowsuite.dto.MarkAllReadResponse;
import com.flowsuite.dto.NotificationPreferenceResponse;
import com.flowsuite.dto.NotificationResponse;
import com.flowsuite.dto.PagedResponse;
import com.flowsuite.dto.UnreadCountResponse;
import com.flowsuite.dto.UpdateNotificationPreferencesRequest;
import com.flowsuite.entity.Notification;
import com.flowsuite.entity.NotificationPreference;
import com.flowsuite.entity.Organization;
import com.flowsuite.entity.User;
import com.flowsuite.enums.AuditEntityType;
import com.flowsuite.enums.NotificationStatus;
import com.flowsuite.enums.NotificationType;
import com.flowsuite.enums.Role;
import com.flowsuite.enums.SubscriptionPlan;
import com.flowsuite.exception.ResourceNotFoundException;
import com.flowsuite.repository.NotificationPreferenceRepository;
import com.flowsuite.repository.NotificationRepository;
import com.flowsuite.repository.UserRepository;
import com.flowsuite.security.UserPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock
    private NotificationRepository notificationRepository;

    @Mock
    private NotificationPreferenceRepository preferenceRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private EmailService emailService;

    @Mock
    private EmailTemplateService emailTemplateService;

    @InjectMocks
    private NotificationService notificationService;

    private Organization org;
    private User owner;

    @BeforeEach
    void setUp() {
        org = Organization.builder()
                .id(1L)
                .name("Acme")
                .slug("acme")
                .plan(SubscriptionPlan.FREE)
                .active(true)
                .build();
        owner = User.builder()
                .id(10L)
                .organization(org)
                .fullName("Owner One")
                .email("owner@acme.com")
                .passwordHash("hash")
                .role(Role.OWNER)
                .active(true)
                .build();

        UserPrincipal principal = UserPrincipal.from(owner);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void getNotificationsUnreadCountMarkReadMarkAllAndDeleteRespectUserAndOrgScope() {
        PageRequest pageable = PageRequest.of(0, 10, Sort.by("createdAt").descending());
        Notification unread = Notification.builder()
                .id(50L)
                .organizationId(1L)
                .recipientUserId(10L)
                .title("Task assigned")
                .message("Task T-1 assigned")
                .type(NotificationType.TASK_ASSIGNED)
                .status(NotificationStatus.UNREAD)
                .relatedEntityType(AuditEntityType.TASK)
                .relatedEntityId(7L)
                .build();

        Page<Notification> page = new PageImpl<>(List.of(unread), pageable, 1);
        when(notificationRepository.findAllByOrganizationIdAndRecipientUserIdWithFilters(
                eq(1L), eq(10L), eq(NotificationStatus.UNREAD), eq(NotificationType.TASK_ASSIGNED), eq(pageable)
        )).thenReturn(page);

        PagedResponse<NotificationResponse> listed = notificationService.getNotifications(
                NotificationStatus.UNREAD, NotificationType.TASK_ASSIGNED, pageable
        );
        assertThat(listed.content()).hasSize(1);
        assertThat(listed.content().getFirst().read()).isFalse();

        when(notificationRepository.countByOrganizationIdAndRecipientUserIdAndStatus(1L, 10L, NotificationStatus.UNREAD))
                .thenReturn(3L);
        UnreadCountResponse count = notificationService.getUnreadCount();
        assertThat(count.unreadCount()).isEqualTo(3L);

        when(notificationRepository.findByIdAndOrganizationIdAndRecipientUserId(50L, 1L, 10L))
                .thenReturn(Optional.of(unread));
        when(notificationRepository.save(any(Notification.class))).thenAnswer(inv -> inv.getArgument(0));

        NotificationResponse read = notificationService.markAsRead(50L);
        assertThat(read.read()).isTrue();
        assertThat(read.status()).isEqualTo(NotificationStatus.READ);
        assertThat(read.readAt()).isNotNull();

        when(notificationRepository.markAllAsRead(eq(1L), eq(10L), any(Instant.class))).thenReturn(2);
        MarkAllReadResponse allRead = notificationService.markAllAsRead();
        assertThat(allRead.updatedCount()).isEqualTo(2);

        notificationService.deleteNotification(50L);
        verify(notificationRepository).delete(unread);

        when(notificationRepository.findByIdAndOrganizationIdAndRecipientUserId(999L, 1L, 10L))
                .thenReturn(Optional.empty());
        assertThatThrownBy(() -> notificationService.markAsRead(999L))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> notificationService.deleteNotification(999L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void preferencesAreCreatedByDefaultUpdatedAndHonoredByTriggers() {
        NotificationPreference existing = NotificationPreference.defaultFor(1L, 10L);
        when(preferenceRepository.findByOrganizationIdAndUserId(1L, 10L)).thenReturn(Optional.of(existing));
        when(preferenceRepository.save(any(NotificationPreference.class))).thenAnswer(inv -> inv.getArgument(0));

        UpdateNotificationPreferencesRequest req = new UpdateNotificationPreferencesRequest(
                false, false, null, null, false, null
        );
        NotificationPreferenceResponse updated = notificationService.updatePreferences(req);

        assertThat(updated.inAppEnabled()).isFalse();
        assertThat(updated.emailEnabled()).isFalse();
        assertThat(updated.taskNotificationsEnabled()).isFalse();
        assertThat(updated.teamNotificationsEnabled()).isTrue();

        // Now dispatch task assigned -> skipped because user disabled in-app, email, and task alerts
        notificationService.notifyTaskAssigned(
                1L, 100L, "Build API", "CORE", "Core App", "HIGH", null, 10L, "owner@acme.com", "Owner One"
        );
        verify(notificationRepository, never()).save(any());
        verify(emailService, never()).sendEmailAsync(any(), any(), any());
    }

    @Test
    void duplicateBillingWebhookNotificationIsSuppressedByDedupKey() {
        when(userRepository.findAllByOrganizationId(1L)).thenReturn(List.of(owner));
        when(preferenceRepository.findByOrganizationIdAndUserId(1L, 10L)).thenReturn(Optional.empty());
        when(emailTemplateService.billingNotificationEmail(any(), any(), any(), any()))
                .thenReturn(new EmailTemplateService.RenderedEmail("Billing", "Paid"));
        when(notificationRepository.existsByOrganizationIdAndRecipientUserIdAndDeduplicationKey(
                1L, 10L, "stripe:evt_123:u:10"
        )).thenReturn(false, true);

        notificationService.notifyBillingEvent(
                1L, "Acme", 9L, AuditEntityType.BILLING, NotificationType.PAYMENT_SUCCEEDED,
                "Payment succeeded", "Invoice paid", "stripe:evt_123"
        );
        notificationService.notifyBillingEvent(
                1L, "Acme", 9L, AuditEntityType.BILLING, NotificationType.PAYMENT_SUCCEEDED,
                "Payment succeeded", "Invoice paid", "stripe:evt_123"
        );

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).save(captor.capture());
        assertThat(captor.getValue().getDeduplicationKey()).isEqualTo("stripe:evt_123:u:10");
    }

    @Test
    void notificationDispatchSwallowsErrorsGracefullyWithoutThrowing() {
        doThrow(new RuntimeException("Simulated DB down"))
                .when(notificationRepository).save(any(Notification.class));

        assertThatCode(() -> notificationService.notifyWelcomeOnRegistration(
                1L, 10L, "owner@acme.com", "Owner", "Acme"
        )).doesNotThrowAnyException();
    }
}
