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

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AuthAndOrganizationIntegrationTest {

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

    @BeforeEach
    void cleanDatabase() {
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
    }

    @Test
    void healthEndpointIsAccessibleWithoutAuth() throws Exception {
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.service").value("FlowSuite"));
    }

    @Test
    void registerLoginRefreshLogoutAndMeFlowWorks() throws Exception {
        String registerPayload = objectMapper.writeValueAsString(Map.of(
                "fullName", "Alice Owner",
                "email", "alice@alpha.io",
                "password", "StrongPass123!",
                "organizationName", "Alpha Workspace"
        ));

        MvcResult registerResult = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.user.email").value("alice@alpha.io"))
                .andExpect(jsonPath("$.user.role").value("OWNER"))
                .andExpect(jsonPath("$.organization.name").value("Alpha Workspace"))
                .andExpect(jsonPath("$.organization.plan").value("FREE"))
                .andReturn();

        JsonNode registerJson = objectMapper.readTree(registerResult.getResponse().getContentAsString());
        String accessToken = registerJson.get("accessToken").asString();
        String refreshToken = registerJson.get("refreshToken").asString();
        long organizationId = registerJson.get("organization").get("id").asLong();

        assertThat(subscriptionRepository.findByOrganizationId(organizationId))
                .isPresent()
                .get()
                .satisfies(sub -> {
                    assertThat(sub.getPlan().name()).isEqualTo("FREE");
                    assertThat(sub.getStatus().name()).isEqualTo("ACTIVE");
                });

        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + refreshToken))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.email").value("alice@alpha.io"))
                .andExpect(jsonPath("$.organization.slug").value("alpha-workspace"));

        MvcResult refreshResult = mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("refreshToken", refreshToken))))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode refreshJson = objectMapper.readTree(refreshResult.getResponse().getContentAsString());
        String rotatedAccessToken = refreshJson.get("accessToken").asString();
        String rotatedRefreshToken = refreshJson.get("refreshToken").asString();
        assertThat(rotatedRefreshToken).isNotEqualTo(refreshToken);

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("refreshToken", refreshToken))))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/auth/logout")
                        .header("Authorization", "Bearer " + rotatedAccessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("refreshToken", rotatedRefreshToken))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("refreshToken", rotatedRefreshToken))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void registerValidationAndDuplicateEmailAreHandledProperly() throws Exception {
        String invalidPayload = objectMapper.writeValueAsString(Map.of(
                "fullName", "",
                "email", "not-an-email",
                "password", "short",
                "organizationName", ""
        ));

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidPayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.email").exists())
                .andExpect(jsonPath("$.validationErrors.password").exists());

        String validPayload = objectMapper.writeValueAsString(Map.of(
                "fullName", "Bob Builder",
                "email", "bob@beta.io",
                "password", "StrongPass123!",
                "organizationName", "Beta Co"
        ));

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validPayload))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validPayload))
                .andExpect(status().isConflict());
    }

    @Test
    void passwordResetFlowUpdatesPasswordAndRevokesExistingRefreshTokens() throws Exception {
        String registerPayload = objectMapper.writeValueAsString(Map.of(
                "fullName", "Carol User",
                "email", "carol@gamma.io",
                "password", "InitialPass123!",
                "organizationName", "Gamma Labs"
        ));

        MvcResult registerResult = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerPayload))
                .andExpect(status().isCreated())
                .andReturn();

        String oldRefreshToken = objectMapper.readTree(registerResult.getResponse().getContentAsString())
                .get("refreshToken").asString();

        MvcResult forgotResult = mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "carol@gamma.io"))))
                .andExpect(status().isOk())
                .andReturn();

        String resetToken = objectMapper.readTree(forgotResult.getResponse().getContentAsString())
                .get("resetToken").asString();
        assertThat(resetToken).isNotBlank();

        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "token", resetToken,
                                "newPassword", "UpdatedPass456!"
                        ))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("refreshToken", oldRefreshToken))))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "carol@gamma.io",
                                "password", "InitialPass123!"
                        ))))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "carol@gamma.io",
                                "password", "UpdatedPass456!"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    @Test
    void organizationEndpointsEnforceRbacAndTenantIsolation() throws Exception {
        MvcResult orgAResult = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "Owner A",
                                "email", "ownera@orga.io",
                                "password", "StrongPass123!",
                                "organizationName", "Org Alpha"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode orgAJson = objectMapper.readTree(orgAResult.getResponse().getContentAsString());
        String ownerAToken = orgAJson.get("accessToken").asString();
        long orgAId = orgAJson.get("organization").get("id").asLong();

        MvcResult orgBResult = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "Owner B",
                                "email", "ownerb@orgb.io",
                                "password", "StrongPass123!",
                                "organizationName", "Org Beta"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode orgBJson = objectMapper.readTree(orgBResult.getResponse().getContentAsString());
        String ownerBToken = orgBJson.get("accessToken").asString();
        long orgBId = orgBJson.get("organization").get("id").asLong();

        assertThat(orgAId).isNotEqualTo(orgBId);

        mockMvc.perform(get("/api/v1/organizations/current")
                        .param("organizationId", String.valueOf(orgBId))
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(orgAId))
                .andExpect(jsonPath("$.name").value("Org Alpha"));

        mockMvc.perform(put("/api/v1/organizations/current")
                        .header("Authorization", "Bearer " + ownerBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "Org Beta Renamed"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(orgBId))
                .andExpect(jsonPath("$.name").value("Org Beta Renamed"));

        mockMvc.perform(get("/api/v1/organizations/current")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Org Alpha"));

        Organization orgA = organizationRepository.findById(orgAId).orElseThrow();
        User member = userRepository.save(User.builder()
                .organization(orgA)
                .fullName("Member A")
                .email("member@orga.io")
                .passwordHash(passwordEncoder.encode("StrongPass123!"))
                .role(Role.MEMBER)
                .active(true)
                .build());
        assertThat(member.getRole()).isEqualTo(Role.MEMBER);

        MvcResult memberLogin = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "member@orga.io",
                                "password", "StrongPass123!"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        String memberToken = objectMapper.readTree(memberLogin.getResponse().getContentAsString())
                .get("accessToken").asString();

        mockMvc.perform(put("/api/v1/organizations/current")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "Unauthorized Rename"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void corsPreflightAndRegistrationAllowConfiguredVercelOriginWithoutExposingProtectedRoutes() throws Exception {
        String vercelOrigin = "https://flow-suite-nu.vercel.app";

        mockMvc.perform(options("/api/v1/auth/register")
                        .header("Origin", vercelOrigin)
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "Content-Type, Authorization"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", vercelOrigin))
                .andExpect(header().string("Access-Control-Allow-Methods", containsString("POST")))
                .andExpect(header().string("Access-Control-Allow-Headers", containsString("Authorization")))
                .andExpect(header().string("Access-Control-Allow-Headers", containsString("Content-Type")));

        mockMvc.perform(options("/api/v1/projects")
                        .header("Origin", vercelOrigin)
                        .header("Access-Control-Request-Method", "GET")
                        .header("Access-Control-Request-Headers", "Authorization"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", vercelOrigin));

        mockMvc.perform(get("/api/v1/projects")
                        .header("Origin", vercelOrigin))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("Access-Control-Allow-Origin", vercelOrigin));

        mockMvc.perform(post("/api/v1/auth/register")
                        .header("Origin", vercelOrigin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "Vercel Signup User",
                                "email", "vercel.signup@flowsuite.io",
                                "password", "StrongPass123!",
                                "organizationName", "Vercel Workspace"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(header().string("Access-Control-Allow-Origin", vercelOrigin))
                .andExpect(jsonPath("$.accessToken").isNotEmpty());

        mockMvc.perform(options("/api/v1/auth/register")
                        .header("Origin", "https://untrusted.example.com")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test
    void registrationActivatesAccountImmediatelyWithoutEmailVerificationAndAllowsImmediateLogin() throws Exception {
        Map<String, String> registerPayload = Map.of(
                "fullName", "Instant User",
                "email", "instant.user@flowsuite.io",
                "password", "StrongPass123!",
                "organizationName", "Instant Org"
        );

        MvcResult regResult = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(registerPayload)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.user.active").value(true))
                .andExpect(jsonPath("$.user.role").value("OWNER"))
                .andExpect(jsonPath("$.organization.plan").value("FREE"))
                .andReturn();

        String regToken = objectMapper.readTree(regResult.getResponse().getContentAsString())
                .get("accessToken").asString();

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + regToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.email").value("instant.user@flowsuite.io"))
                .andExpect(jsonPath("$.user.active").value(true));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "instant.user@flowsuite.io",
                                "password", "StrongPass123!"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.user.active").value(true));

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(registerPayload)))
                .andExpect(status().isConflict());
    }
}
