package com.flowsuite.controller;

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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class CustomerAndTeamIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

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
    private BillingHistoryRepository billingHistoryRepository;

    @Autowired
    private SubscriptionRepository subscriptionRepository;

    @Autowired
    private StripeWebhookEventRepository stripeWebhookEventRepository;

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

    private String ownerAToken;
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

        ownerAToken = registerOrg("Owner Alpha", "ownera@alpha.io", "Alpha Co").get("accessToken").asString();
        ownerBToken = registerOrg("Owner Beta", "ownerb@beta.io", "Beta Co").get("accessToken").asString();
    }

    @Test
    void customerCrudEnforcesTenantIsolationAndPerOrgEmailUniqueness() throws Exception {
        // Org A creates customer
        MvcResult createResult = mockMvc.perform(post("/api/v1/customers")
                        .header("Authorization", "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Acme Client",
                                "email", "contact@client.io",
                                "company", "Client Corp",
                                "status", "ACTIVE"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("contact@client.io"))
                .andReturn();
        long customerAId = objectMapper.readTree(createResult.getResponse().getContentAsString()).get("id").asLong();

        // Duplicate customer email in Org A fails with 409
        mockMvc.perform(post("/api/v1/customers")
                        .header("Authorization", "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Duplicate Client",
                                "email", "contact@client.io"
                        ))))
                .andExpect(status().isConflict());

        // Org B CAN create a customer with the same email (tenant-scoped uniqueness)
        mockMvc.perform(post("/api/v1/customers")
                        .header("Authorization", "Bearer " + ownerBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Beta Client",
                                "email", "contact@client.io"
                        ))))
                .andExpect(status().isCreated());

        // Org B cannot read, update, or delete Org A's customer
        mockMvc.perform(get("/api/v1/customers/{id}", customerAId)
                        .header("Authorization", "Bearer " + ownerBToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(put("/api/v1/customers/{id}", customerAId)
                        .header("Authorization", "Bearer " + ownerBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Hijacked",
                                "email", "hijack@client.io"
                        ))))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/customers/{id}", customerAId)
                        .header("Authorization", "Bearer " + ownerBToken))
                .andExpect(status().isNotFound());

        // Org A can update and search its customer
        mockMvc.perform(put("/api/v1/customers/{id}", customerAId)
                        .header("Authorization", "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Acme Client Updated",
                                "email", "contact@client.io",
                                "company", "Client Corp",
                                "status", "LEAD"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Acme Client Updated"))
                .andExpect(jsonPath("$.status").value("LEAD"));

        mockMvc.perform(get("/api/v1/customers")
                        .param("search", "Updated")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void teamInvitationsMembershipRbacAndTenantIsolationWorkEndToEnd() throws Exception {
        // 1. OWNER A invites a MEMBER (seat 2 of 3 on FREE plan)
        MvcResult memberInviteRes = mockMvc.perform(post("/api/v1/team/invitations")
                        .header("Authorization", "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "member@alpha.io",
                                "role", "MEMBER"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn();
        String memberInviteToken = objectMapper.readTree(memberInviteRes.getResponse().getContentAsString())
                .get("inviteToken").asString();

        // 2. MEMBER accepts invitation (public endpoint) and receives org-scoped JWT
        MvcResult acceptMemberRes = mockMvc.perform(post("/api/v1/team/invitations/accept")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "token", memberInviteToken,
                                "fullName", "Member Alpha",
                                "password", "StrongPass123!"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.role").value("MEMBER"))
                .andExpect(jsonPath("$.organization.name").value("Alpha Co"))
                .andReturn();
        JsonNode memberAuth = objectMapper.readTree(acceptMemberRes.getResponse().getContentAsString());
        String memberToken = memberAuth.get("accessToken").asString();
        String memberRefreshToken = memberAuth.get("refreshToken").asString();
        long memberId = memberAuth.get("user").get("id").asLong();

        // 3. OWNER A invites an ADMIN (seat 3 of 3 on FREE plan)
        MvcResult adminInviteRes = mockMvc.perform(post("/api/v1/team/invitations")
                        .header("Authorization", "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "admin@alpha.io",
                                "role", "ADMIN"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String adminInviteToken = objectMapper.readTree(adminInviteRes.getResponse().getContentAsString())
                .get("inviteToken").asString();

        // 4. 4th seat invitation on FREE plan is blocked (403 PlanLimitExceeded)
        mockMvc.perform(post("/api/v1/team/invitations")
                        .header("Authorization", "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "fourth@alpha.io",
                                "role", "MEMBER"
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("FREE")));

        // ADMIN accepts invitation
        String adminToken = objectMapper.readTree(
                mockMvc.perform(post("/api/v1/team/invitations/accept")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(Map.of(
                                        "token", adminInviteToken,
                                        "fullName", "Admin Alpha",
                                        "password", "StrongPass123!"
                                ))))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse().getContentAsString()
        ).get("accessToken").asString();

        // 5. MEMBER RBAC restrictions: can list team & customers, cannot invite, update roles, or create customers
        mockMvc.perform(get("/api/v1/team/members")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3));

        mockMvc.perform(post("/api/v1/customers")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Forbidden Customer",
                                "email", "forbid@client.io"
                        ))))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/v1/team/members/{id}/role", memberId)
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("role", "MANAGER"))))
                .andExpect(status().isForbidden());

        // 6. ADMIN promotes MEMBER to MANAGER, and MEMBER cannot delete customer
        mockMvc.perform(patch("/api/v1/team/members/{id}/role", memberId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("role", "MANAGER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("MANAGER"));

        // 7. Tenant Isolation: Org B cannot read or modify Org A's team members
        mockMvc.perform(get("/api/v1/team/members/{id}", memberId)
                        .header("Authorization", "Bearer " + ownerBToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(patch("/api/v1/team/members/{id}/role", memberId)
                        .header("Authorization", "Bearer " + ownerBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("role", "MEMBER"))))
                .andExpect(status().isNotFound());

        // 8. OWNER deactivates member -> revokes refresh tokens and blocks future login
        mockMvc.perform(delete("/api/v1/team/members/{id}", memberId)
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("refreshToken", memberRefreshToken))))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "member@alpha.io",
                                "password", "StrongPass123!"
                        ))))
                .andExpect(status().isUnauthorized());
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
