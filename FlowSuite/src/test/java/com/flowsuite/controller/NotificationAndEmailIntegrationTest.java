package com.flowsuite.controller;

import com.flowsuite.enums.SubscriptionPlan;
import com.flowsuite.repository.AuditLogRepository;
import com.flowsuite.repository.BillingHistoryRepository;
import com.flowsuite.repository.CustomerRepository;
import com.flowsuite.repository.MonthlyApiUsageRepository;
import com.flowsuite.repository.NotificationPreferenceRepository;
import com.flowsuite.repository.NotificationRepository;
import com.flowsuite.repository.OrganizationRepository;
import com.flowsuite.repository.PasswordResetTokenRepository;
import com.flowsuite.repository.ProjectRepository;
import com.flowsuite.repository.RefreshTokenRepository;
import com.flowsuite.repository.StripeWebhookEventRepository;
import com.flowsuite.repository.SubscriptionRepository;
import com.flowsuite.repository.TaskRepository;
import com.flowsuite.repository.TeamInvitationRepository;
import com.flowsuite.repository.UserRepository;
import com.flowsuite.service.EmailService;
import com.flowsuite.service.StripeGateway;
import com.flowsuite.service.UsageTrackingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "app.mail.enabled=true",
        "spring.mail.host=localhost",
        "spring.mail.port=2525"
})
@AutoConfigureMockMvc
class NotificationAndEmailIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private NotificationPreferenceRepository notificationPreferenceRepository;

    @Autowired
    private EmailService emailService;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private MonthlyApiUsageRepository monthlyApiUsageRepository;

    @Autowired
    private UsageTrackingService usageTrackingService;

    @Autowired
    private BillingHistoryRepository billingHistoryRepository;

    @Autowired
    private StripeWebhookEventRepository stripeWebhookEventRepository;

    @Autowired
    private SubscriptionRepository subscriptionRepository;

    @Autowired
    private TaskRepository taskRepository;

    @Autowired
    private ProjectRepository projectRepository;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private TeamInvitationRepository teamInvitationRepository;

    @Autowired
    private PasswordResetTokenRepository passwordResetTokenRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private OrganizationRepository organizationRepository;

    @MockitoBean
    private JavaMailSender javaMailSender;

    @MockitoBean
    private StripeGateway stripeGateway;

    private String ownerAToken;
    private long orgAId;
    private String ownerBToken;

    @BeforeEach
    void setUp() throws Exception {
        reset(javaMailSender, stripeGateway);
        doNothing().when(javaMailSender).send(any(SimpleMailMessage.class));

        emailService.clearDeduplicationCache();
        usageTrackingService.clearInMemoryState();
        notificationRepository.deleteAll();
        notificationPreferenceRepository.deleteAll();
        auditLogRepository.deleteAll();
        monthlyApiUsageRepository.deleteAll();
        billingHistoryRepository.deleteAll();
        stripeWebhookEventRepository.deleteAll();
        subscriptionRepository.deleteAll();
        taskRepository.deleteAll();
        projectRepository.deleteAll();
        customerRepository.deleteAll();
        teamInvitationRepository.deleteAll();
        passwordResetTokenRepository.deleteAll();
        refreshTokenRepository.deleteAll();
        userRepository.deleteAll();
        organizationRepository.deleteAll();

        JsonNode orgA = registerOrg("Owner Alpha", "ownera@alpha.io", "Alpha Co");
        ownerAToken = orgA.get("accessToken").asString();
        orgAId = orgA.get("organization").get("id").asLong();

        JsonNode orgB = registerOrg("Owner Beta", "ownerb@beta.io", "Beta Co");
        ownerBToken = orgB.get("accessToken").asString();
    }

    @Test
    void triggersEmailsAndInAppNotificationsAcrossTeamProjectTaskBillingAndAuthFlows() throws Exception {
        // 1. Registration created WELCOME notification & welcome email
        mockMvc.perform(get("/api/v1/notifications")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].type", hasItem("WELCOME")));

        verify(javaMailSender, timeout(3000).atLeastOnce()).send(any(SimpleMailMessage.class));

        // 2. Team invitation created & accepted
        MvcResult inviteRes = mockMvc.perform(post("/api/v1/team/invitations")
                        .header("Authorization", "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "membera@alpha.io",
                                "role", "MEMBER"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String inviteToken = objectMapper.readTree(inviteRes.getResponse().getContentAsString())
                .get("inviteToken").asString();

        MvcResult acceptRes = mockMvc.perform(post("/api/v1/team/invitations/accept")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "token", inviteToken,
                                "fullName", "Member Alpha",
                                "password", "StrongPass123!"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode acceptJson = objectMapper.readTree(acceptRes.getResponse().getContentAsString());
        String memberToken = acceptJson.get("accessToken").asString();
        long memberUserId = acceptJson.get("user").get("id").asLong();

        // Owner sees TEAM_INVITATION_CREATED and TEAM_INVITATION_ACCEPTED
        mockMvc.perform(get("/api/v1/notifications")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].type", hasItem("TEAM_INVITATION_CREATED")))
                .andExpect(jsonPath("$.content[*].type", hasItem("TEAM_INVITATION_ACCEPTED")));

        // 3. Project created + updated notifies teammate; Task assigned notifies assignee; Member updating task status notifies creator
        MvcResult projRes = mockMvc.perform(post("/api/v1/projects")
                        .header("Authorization", "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Core App",
                                "code", "CORE1",
                                "status", "ACTIVE"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        long projectId = objectMapper.readTree(projRes.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(put("/api/v1/projects/{id}", projectId)
                        .header("Authorization", "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Core App v2",
                                "code", "CORE1",
                                "status", "ACTIVE"
                        ))))
                .andExpect(status().isOk());

        MvcResult taskRes = mockMvc.perform(post("/api/v1/tasks")
                        .header("Authorization", "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "projectId", projectId,
                                "title", "Implement Notifications",
                                "priority", "HIGH",
                                "assigneeId", memberUserId
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        long taskId = objectMapper.readTree(taskRes.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(patch("/api/v1/tasks/{id}/status", taskId)
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "DONE"))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/notifications")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].type", hasItem("PROJECT_CREATED")))
                .andExpect(jsonPath("$.content[*].type", hasItem("PROJECT_UPDATED")))
                .andExpect(jsonPath("$.content[*].type", hasItem("TASK_ASSIGNED")));

        mockMvc.perform(get("/api/v1/notifications")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].type", hasItem("TASK_STATUS_UPDATED")));

        // 4. Read/unread counts, mark-one-read, read-all, delete, and tenant/user isolation
        MvcResult memberUnreadRes = mockMvc.perform(get("/api/v1/notifications/unread-count")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andReturn();
        long initialUnread = objectMapper.readTree(memberUnreadRes.getResponse().getContentAsString())
                .get("unreadCount").asLong();
        assertThat(initialUnread).isGreaterThanOrEqualTo(4L);

        MvcResult memberListRes = mockMvc.perform(get("/api/v1/notifications")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andReturn();
        long memberNotifId = objectMapper.readTree(memberListRes.getResponse().getContentAsString())
                .get("content").get(0).get("id").asLong();

        // Owner A and Org B cannot read or delete Member A's notification
        mockMvc.perform(patch("/api/v1/notifications/{id}/read", memberNotifId)
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/notifications/{id}", memberNotifId)
                        .header("Authorization", "Bearer " + ownerBToken))
                .andExpect(status().isNotFound());

        // Member A marks one read, checks unread decremented, then marks all read & deletes one
        mockMvc.perform(patch("/api/v1/notifications/{id}/read", memberNotifId)
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true))
                .andExpect(jsonPath("$.status").value("READ"));

        mockMvc.perform(get("/api/v1/notifications/unread-count")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(initialUnread - 1));

        mockMvc.perform(patch("/api/v1/notifications/read-all")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updatedCount").value(initialUnread - 1));

        mockMvc.perform(get("/api/v1/notifications/unread-count")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0));

        mockMvc.perform(delete("/api/v1/notifications/{id}", memberNotifId)
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isNoContent());

        // 5. Notification preferences
        mockMvc.perform(get("/api/v1/notifications/preferences")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emailEnabled").value(true))
                .andExpect(jsonPath("$.inAppEnabled").value(true));

        mockMvc.perform(put("/api/v1/notifications/preferences")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "emailEnabled", false,
                                "taskNotificationsEnabled", false
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emailEnabled").value(false))
                .andExpect(jsonPath("$.taskNotificationsEnabled").value(false));

        // 6. Password reset request still returns 200 even when SMTP throws!
        doThrow(new MailSendException("SMTP unavailable"))
                .when(javaMailSender).send(any(SimpleMailMessage.class));

        mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "ownera@alpha.io"))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/notifications")
                        .param("type", "PASSWORD_RESET_REQUESTED")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void duplicateStripeWebhookEventDoesNotCreateDuplicateNotificationsOrEmails() throws Exception {
        // Clear initial registration emails before counting billing webhook mail
        verify(javaMailSender, timeout(3000).times(2)).send(any(SimpleMailMessage.class));
        reset(javaMailSender);
        doNothing().when(javaMailSender).send(any(SimpleMailMessage.class));

        when(stripeGateway.parseAndVerifyWebhook("{}", "sig_dup"))
                .thenReturn(new StripeGateway.ParsedStripeEvent(
                        "evt_bill_999",
                        "invoice.payment_succeeded",
                        "in_999",
                        "cus_999",
                        "sub_999",
                        "in_999",
                        "pi_999",
                        "https://stripe.test/inv",
                        "paid",
                        "active",
                        false,
                        49900L,
                        "INR",
                        orgAId,
                        SubscriptionPlan.STARTER,
                        null,
                        null,
                        Instant.now(),
                        Instant.now().plus(30, ChronoUnit.DAYS)
                ));

        // Send identical webhook twice
        mockMvc.perform(post("/api/v1/billing/webhook")
                        .header("Stripe-Signature", "sig_dup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.duplicate").value(false));

        mockMvc.perform(post("/api/v1/billing/webhook")
                        .header("Stripe-Signature", "sig_dup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.duplicate").value(true));

        // Exactly ONE PAYMENT_SUCCEEDED in-app notification for Owner Alpha
        mockMvc.perform(get("/api/v1/notifications")
                        .param("type", "PAYMENT_SUCCEEDED")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        // Wait briefly for async email and verify exactly ONE billing email was sent
        ArgumentCaptor<SimpleMailMessage> mailCaptor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(javaMailSender, timeout(3000).times(1)).send(mailCaptor.capture());
        assertThat(mailCaptor.getValue().getTo()).containsExactly("ownera@alpha.io");
        assertThat(mailCaptor.getValue().getSubject()).contains("Payment succeeded");
    }

    private JsonNode registerOrg(String fullName, String email, String orgName) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", fullName,
                                "email", email,
                                "password", "StrongPass123!",
                                "organizationName", orgName
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }
}
