package com.flowsuite.controller;

import com.flowsuite.entity.MonthlyApiUsage;
import com.flowsuite.entity.Organization;
import com.flowsuite.entity.User;
import com.flowsuite.enums.AuditAction;
import com.flowsuite.enums.AuditEntityType;
import com.flowsuite.enums.Role;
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
import com.flowsuite.service.UsageTrackingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AuditAndUsageIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private MonthlyApiUsageRepository monthlyApiUsageRepository;

    @Autowired
    private UsageTrackingService usageTrackingService;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private NotificationPreferenceRepository notificationPreferenceRepository;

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

    @Autowired
    private PasswordEncoder passwordEncoder;

    private String ownerAToken;
    private long orgAId;
    private long ownerAUserId;
    private String ownerBToken;

    @BeforeEach
    void setUp() throws Exception {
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
        ownerAUserId = orgA.get("user").get("id").asLong();

        JsonNode orgB = registerOrg("Owner Beta", "ownerb@beta.io", "Beta Co");
        ownerBToken = orgB.get("accessToken").asString();
    }

    @Test
    void auditTrailCapturesAuthWorkspaceTeamBillingEventsFiltersAndEnforcesIsolationAndRbac() throws Exception {
        // Failed login & successful login + logout
        mockMvc.perform(post("/api/v1/auth/login")
                        .header("X-Forwarded-For", "203.0.113.10")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "ownera@alpha.io",
                                "password", "WrongPassword!"
                        ))))
                .andExpect(status().isUnauthorized());

        String refreshToken = loginFull("ownera@alpha.io").get("refreshToken").asString();
        mockMvc.perform(post("/api/v1/auth/logout")
                        .header("Authorization", "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("refreshToken", refreshToken))))
                .andExpect(status().isOk());

        // Project, Task, Customer, Team invitation, Billing plan change
        long projectId = createProject(ownerAToken, "Alpha Core", "ALPHA1");
        createTask(ownerAToken, projectId, "Initial Task");

        mockMvc.perform(post("/api/v1/customers")
                        .header("Authorization", "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Acme Client",
                                "email", "client@acme.io",
                                "company", "Acme"
                        ))))
                .andExpect(status().isCreated());

        MvcResult inviteResult = mockMvc.perform(post("/api/v1/team/invitations")
                        .header("Authorization", "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "invitee@alpha.io",
                                "role", "MEMBER"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        long invitationId = objectMapper.readTree(inviteResult.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(delete("/api/v1/team/invitations/{id}", invitationId)
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api/v1/billing/subscription/change-plan")
                        .header("Authorization", "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "targetPlan", "STARTER",
                                "startTrial", false
                        ))))
                .andExpect(status().isOk());

        // OWNER and ADMIN can read audit logs; MANAGER and MEMBER are forbidden
        Organization orgA = organizationRepository.findById(orgAId).orElseThrow();
        User adminA = createUserInOrg(orgA, "Admin Alpha", "admina@alpha.io", Role.ADMIN);
        User managerA = createUserInOrg(orgA, "Manager Alpha", "managera@alpha.io", Role.MANAGER);
        User memberA = createUserInOrg(orgA, "Member Alpha", "membera@alpha.io", Role.MEMBER);
        String adminToken = loginFull(adminA.getEmail()).get("accessToken").asString();
        String managerToken = loginFull(managerA.getEmail()).get("accessToken").asString();
        String memberToken = loginFull(memberA.getEmail()).get("accessToken").asString();

        mockMvc.perform(get("/api/v1/audit-logs")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/audit-logs")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isForbidden());

        MvcResult allLogsRes = mockMvc.perform(get("/api/v1/audit-logs")
                        .param("size", "50")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].action", hasItem("USER_LOGIN_FAILED")))
                .andExpect(jsonPath("$.content[*].action", hasItem("USER_LOGOUT")))
                .andExpect(jsonPath("$.content[*].action", hasItem("PROJECT_CREATED")))
                .andExpect(jsonPath("$.content[*].action", hasItem("TASK_CREATED")))
                .andExpect(jsonPath("$.content[*].action", hasItem("CUSTOMER_CREATED")))
                .andExpect(jsonPath("$.content[*].action", hasItem("TEAM_MEMBER_INVITED")))
                .andExpect(jsonPath("$.content[*].action", hasItem("SUBSCRIPTION_UPGRADED")))
                .andReturn();

        JsonNode allLogs = objectMapper.readTree(allLogsRes.getResponse().getContentAsString()).get("content");
        long sampleLogId = allLogs.get(0).get("id").asLong();
        String rawBody = allLogsRes.getResponse().getContentAsString();
        assertThat(rawBody).doesNotContain("WrongPassword!");
        assertThat(rawBody).doesNotContain("StrongPass123!");

        // Filtering by action, entityType, userId, date range & allowlisted sort
        Instant from = Instant.now().minus(1, ChronoUnit.HOURS);
        Instant to = Instant.now().plus(1, ChronoUnit.HOURS);
        mockMvc.perform(get("/api/v1/audit-logs")
                        .param("action", AuditAction.PROJECT_CREATED.name())
                        .param("userId", String.valueOf(ownerAUserId))
                        .param("entityType", AuditEntityType.PROJECT.name())
                        .param("from", from.toString())
                        .param("to", to.toString())
                        .param("sort", "createdAt,desc")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].entityId").value(projectId));

        // Disallowed sort field rejected with 400
        mockMvc.perform(get("/api/v1/audit-logs")
                        .param("sort", "summary,asc")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isBadRequest());

        // Org B cannot read Org A's audit log
        mockMvc.perform(get("/api/v1/audit-logs/{id}", sampleLogId)
                        .header("Authorization", "Bearer " + ownerBToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void usageDashboardCalculatesCountsAndPermissionsCorrectly() throws Exception {
        Organization orgA = organizationRepository.findById(orgAId).orElseThrow();
        User manager = createUserInOrg(orgA, "Manager Alpha", "manageru@alpha.io", Role.MANAGER);
        User member = createUserInOrg(orgA, "Member Alpha", "memberu@alpha.io", Role.MEMBER);
        String managerToken = loginFull(manager.getEmail()).get("accessToken").asString();
        String memberToken = loginFull(member.getEmail()).get("accessToken").asString();

        long projectId = createProject(ownerAToken, "Beta App", "BETA1");
        long taskId = createTask(ownerAToken, projectId, "Task One");
        mockMvc.perform(patch("/api/v1/tasks/{id}/status", taskId)
                        .header("Authorization", "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "DONE"))))
                .andExpect(status().isOk());

        // MEMBER cannot access usage endpoints; MANAGER and OWNER can
        mockMvc.perform(get("/api/v1/usage/dashboard")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/usage/dashboard")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.organizationId").value(orgAId))
                .andExpect(jsonPath("$.plan").value("FREE"))
                .andExpect(jsonPath("$.totalMembers").value(3))
                .andExpect(jsonPath("$.activeMembers").value(3))
                .andExpect(jsonPath("$.totalProjects").value(1))
                .andExpect(jsonPath("$.totalTasks").value(1))
                .andExpect(jsonPath("$.completedTasks").value(1))
                .andExpect(jsonPath("$.seats.limit").value(3))
                .andExpect(jsonPath("$.seats.remaining").value(0))
                .andExpect(jsonPath("$.projects.limit").value(2))
                .andExpect(jsonPath("$.projects.remaining").value(1));

        mockMvc.perform(get("/api/v1/usage/current")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.apiRequestsLimit").value(1000))
                .andExpect(jsonPath("$.activeSeats").value(3))
                .andExpect(jsonPath("$.totalProjects").value(1));

        mockMvc.perform(get("/api/v1/usage/limits")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.seats.used").value(3))
                .andExpect(jsonPath("$.apiRequests.limit").value(1000));

        mockMvc.perform(get("/api/v1/usage/history")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void monthlyApiQuotaBlocksWorkspaceEndpointsWhenExhaustedWhileKeepingBillingAndUsageReachable() throws Exception {
        usageTrackingService.clearInMemoryState();
        monthlyApiUsageRepository.saveAndFlush(MonthlyApiUsage.builder()
                .organizationId(orgAId)
                .usageYearMonth(usageTrackingService.currentYearMonth())
                .requestCount(1_000L)
                .lastRequestAt(Instant.now())
                .build());

        // Workspace endpoints return 403 when FREE limit of 1,000/month is exhausted
        mockMvc.perform(get("/api/v1/projects")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isForbidden());

        // Usage & Billing remain reachable so the tenant can inspect usage and upgrade
        mockMvc.perform(get("/api/v1/usage/current")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.apiRequestsUsed").value(1001))
                .andExpect(jsonPath("$.remainingApiRequests").value(0));

        mockMvc.perform(post("/api/v1/billing/subscription/change-plan")
                        .header("Authorization", "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "targetPlan", "STARTER",
                                "startTrial", false
                        ))))
                .andExpect(status().isOk());

        // Plan cache was evicted by SubscriptionService -> projects endpoint immediately works again
        mockMvc.perform(get("/api/v1/projects")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isOk());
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

    private User createUserInOrg(Organization org, String fullName, String email, Role role) {
        return userRepository.save(User.builder()
                .organization(org)
                .fullName(fullName)
                .email(email)
                .passwordHash(passwordEncoder.encode("StrongPass123!"))
                .role(role)
                .active(true)
                .build());
    }

    private JsonNode loginFull(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", "StrongPass123!"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private long createProject(String token, String name, String code) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/projects")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", name,
                                "code", code,
                                "status", "ACTIVE"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    private long createTask(String token, long projectId, String title) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/tasks")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "projectId", projectId,
                                "title", title,
                                "priority", "MEDIUM"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }
}
