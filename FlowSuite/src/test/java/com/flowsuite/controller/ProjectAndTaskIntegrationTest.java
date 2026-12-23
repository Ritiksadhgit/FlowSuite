package com.flowsuite.controller;

import com.flowsuite.entity.Organization;
import com.flowsuite.entity.User;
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
class ProjectAndTaskIntegrationTest {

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

    @Autowired
    private PasswordEncoder passwordEncoder;

    private String ownerAToken;
    private long orgAId;
    private String ownerBToken;
    private long ownerBUserId;

    @BeforeEach
    void setUpTenants() throws Exception {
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
        ownerBUserId = orgB.get("user").get("id").asLong();
    }

    @Test
    void tenantIsolationPreventsOrgBFromAccessingOrMutatingOrgAProjectsAndTasks() throws Exception {
        // Org A creates a project and a task
        long projectAId = createProject(ownerAToken, "Alpha Core", "ALPHA1");
        long taskAId = createTask(ownerAToken, projectAId, "Alpha Task", null);

        // Org B listing projects sees 0 items
        mockMvc.perform(get("/api/v1/projects")
                        .header("Authorization", "Bearer " + ownerBToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        // Org B cannot read, update, or delete Org A's project
        mockMvc.perform(get("/api/v1/projects/{id}", projectAId)
                        .header("Authorization", "Bearer " + ownerBToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(put("/api/v1/projects/{id}", projectAId)
                        .header("Authorization", "Bearer " + ownerBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Hijacked",
                                "code", "HIJ"
                        ))))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/projects/{id}", projectAId)
                        .header("Authorization", "Bearer " + ownerBToken))
                .andExpect(status().isNotFound());

        // Org B cannot list or create tasks inside Org A's project
        mockMvc.perform(get("/api/v1/projects/{id}/tasks", projectAId)
                        .header("Authorization", "Bearer " + ownerBToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/projects/{id}/tasks", projectAId)
                        .header("Authorization", "Bearer " + ownerBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("title", "Cross-tenant task"))))
                .andExpect(status().isNotFound());

        // Org B cannot read, update, or delete Org A's task
        mockMvc.perform(get("/api/v1/tasks/{id}", taskAId)
                        .header("Authorization", "Bearer " + ownerBToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(patch("/api/v1/tasks/{id}/status", taskAId)
                        .header("Authorization", "Bearer " + ownerBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "DONE"))))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/tasks/{id}", taskAId)
                        .header("Authorization", "Bearer " + ownerBToken))
                .andExpect(status().isNotFound());

        // Org A cannot assign an Org B user to an Org A task
        mockMvc.perform(post("/api/v1/tasks")
                        .header("Authorization", "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "projectId", projectAId,
                                "title", "Invalid Assignee Task",
                                "assigneeId", ownerBUserId
                        ))))
                .andExpect(status().isNotFound());
    }

    @Test
    void rbacEnforcesPermissionsAcrossOwnerManagerAndMemberRoles() throws Exception {
        Organization orgA = organizationRepository.findById(orgAId).orElseThrow();
        User manager = createUserInOrg(orgA, "Manager A", "manager@alpha.io", Role.MANAGER);
        User member = createUserInOrg(orgA, "Member A", "member@alpha.io", Role.MEMBER);

        String managerToken = login("manager@alpha.io");
        String memberToken = login("member@alpha.io");

        // MANAGER can create a project
        long projectId = createProject(managerToken, "Manager Project", "MGR1");

        // MEMBER cannot create, update, or delete projects
        mockMvc.perform(post("/api/v1/projects")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Member Project",
                                "code", "MEM1"
                        ))))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/v1/projects/{id}", projectId)
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Renamed",
                                "code", "MGR1"
                        ))))
                .andExpect(status().isForbidden());

        // MANAGER cannot delete a project (only OWNER or ADMIN)
        mockMvc.perform(delete("/api/v1/projects/{id}", projectId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isForbidden());

        // MANAGER creates two tasks: one assigned to member, one unassigned
        long memberTaskId = createTask(managerToken, projectId, "Assigned to Member", member.getId());
        long managerTaskId = createTask(managerToken, projectId, "Manager Task", manager.getId());

        // MEMBER can view project and tasks
        mockMvc.perform(get("/api/v1/projects/{id}/tasks", projectId)
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        // MEMBER cannot create or delete tasks
        mockMvc.perform(post("/api/v1/tasks")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "projectId", projectId,
                                "title", "Unauthorized Task"
                        ))))
                .andExpect(status().isForbidden());

        // MEMBER can update status of their own assigned task
        mockMvc.perform(patch("/api/v1/tasks/{id}/status", memberTaskId)
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "IN_PROGRESS"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));

        // MEMBER cannot update status of someone else's task
        mockMvc.perform(patch("/api/v1/tasks/{id}/status", managerTaskId)
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "DONE"))))
                .andExpect(status().isForbidden());

        // OWNER can delete the project and cascade-remove its tasks
        mockMvc.perform(delete("/api/v1/projects/{id}", projectId)
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/tasks/{id}", memberTaskId)
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void freePlanEnforcesTwoProjectLimitAndAllowsFiltering() throws Exception {
        createProject(ownerAToken, "Project One", "PRJ1");
        createProject(ownerAToken, "Project Two", "PRJ2");

        // 3rd project on FREE plan is blocked
        mockMvc.perform(post("/api/v1/projects")
                        .header("Authorization", "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Project Three",
                                "code", "PRJ3"
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("FREE")));

        // Filter projects by search term
        mockMvc.perform(get("/api/v1/projects")
                        .param("search", "PRJ2")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].code").value("PRJ2"));

        // Invalid sort property returns 400 Bad Request instead of 500
        mockMvc.perform(get("/api/v1/projects")
                        .param("sort", "nonExistentField,desc")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isBadRequest());

        // Invalid status query param returns 400 Bad Request
        mockMvc.perform(get("/api/v1/projects")
                        .param("status", "INVALID_STATUS")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isBadRequest());

        // Oversized page request is capped at 100
        mockMvc.perform(get("/api/v1/projects")
                        .param("size", "500")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(100));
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

    private String login(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", "StrongPass123!"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("accessToken").asString();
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

    private long createTask(String token, long projectId, String title, Long assigneeId) throws Exception {
        Map<String, Object> body = assigneeId != null
                ? Map.of("projectId", projectId, "title", title, "assigneeId", assigneeId, "priority", "HIGH")
                : Map.of("projectId", projectId, "title", title, "priority", "MEDIUM");

        MvcResult result = mockMvc.perform(post("/api/v1/tasks")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }
}
