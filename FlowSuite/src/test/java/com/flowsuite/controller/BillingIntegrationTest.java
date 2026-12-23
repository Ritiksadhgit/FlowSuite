package com.flowsuite.controller;

import com.flowsuite.entity.Organization;
import com.flowsuite.entity.User;
import com.flowsuite.enums.Role;
import com.flowsuite.enums.SubscriptionPlan;
import com.flowsuite.exception.BadRequestException;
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
import com.flowsuite.service.StripeGateway;
import com.flowsuite.service.UsageTrackingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class BillingIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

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

    @MockitoBean
    private StripeGateway stripeGateway;

    private String ownerAToken;
    private long orgAId;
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

        JsonNode orgB = registerOrg("Owner Beta", "ownerb@beta.io", "Beta Co");
        ownerBToken = orgB.get("accessToken").asString();
    }

    @Test
    void plansEndpointListsAllFourPlansAndBillingEndpointsEnforceRbac() throws Exception {
        Organization orgA = organizationRepository.findById(orgAId).orElseThrow();
        userRepository.save(User.builder()
                .organization(orgA)
                .fullName("Manager A")
                .email("manager@alpha.io")
                .passwordHash(passwordEncoder.encode("StrongPass123!"))
                .role(Role.MANAGER)
                .active(true)
                .build());
        userRepository.save(User.builder()
                .organization(orgA)
                .fullName("Member A")
                .email("member@alpha.io")
                .passwordHash(passwordEncoder.encode("StrongPass123!"))
                .role(Role.MEMBER)
                .active(true)
                .build());

        String managerToken = login("manager@alpha.io");
        String memberToken = login("member@alpha.io");

        // All authenticated roles can view available plans
        mockMvc.perform(get("/api/v1/billing/plans")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].plan").value("FREE"))
                .andExpect(jsonPath("$[1].plan").value("STARTER"))
                .andExpect(jsonPath("$[2].plan").value("PROFESSIONAL"))
                .andExpect(jsonPath("$[3].plan").value("ENTERPRISE"));

        // MANAGER and MEMBER are blocked from subscription & billing operations
        for (String restrictedToken : new String[]{managerToken, memberToken}) {
            mockMvc.perform(get("/api/v1/billing/subscription")
                            .header("Authorization", "Bearer " + restrictedToken))
                    .andExpect(status().isForbidden());

            mockMvc.perform(post("/api/v1/billing/checkout-session")
                            .header("Authorization", "Bearer " + restrictedToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("plan", "STARTER"))))
                    .andExpect(status().isForbidden());

            mockMvc.perform(post("/api/v1/billing/subscription/change-plan")
                            .header("Authorization", "Bearer " + restrictedToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("targetPlan", "STARTER"))))
                    .andExpect(status().isForbidden());

            mockMvc.perform(get("/api/v1/billing/history")
                            .header("Authorization", "Bearer " + restrictedToken))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void checkoutWebhookUpgradeLimitsCancelAndTenantIsolationWorkEndToEnd() throws Exception {
        // On FREE plan, Org A can create 2 projects; 3rd fails
        createProject(ownerAToken, "Project 1", "P1");
        createProject(ownerAToken, "Project 2", "P2");
        mockMvc.perform(post("/api/v1/projects")
                        .header("Authorization", "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "Project 3", "code", "P3"))))
                .andExpect(status().isForbidden());

        // Initiate Stripe Checkout Session for PROFESSIONAL
        when(stripeGateway.createCheckoutSession(any())).thenReturn(
                new StripeGateway.CheckoutSessionResult(
                        "cs_test_alpha_pro",
                        "https://checkout.stripe.com/pay/cs_test_alpha_pro",
                        "unpaid",
                        null,
                        null,
                        orgAId,
                        SubscriptionPlan.PROFESSIONAL
                )
        );

        mockMvc.perform(post("/api/v1/billing/checkout-session")
                        .header("Authorization", "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "plan", "PROFESSIONAL",
                                "startTrial", false
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sessionId").value("cs_test_alpha_pro"))
                .andExpect(jsonPath("$.paymentStatus").value("PENDING"));

        // Tenant isolation: Org B cannot inspect Org A's checkout session status
        mockMvc.perform(get("/api/v1/billing/payment-status")
                        .param("sessionId", "cs_test_alpha_pro")
                        .header("Authorization", "Bearer " + ownerBToken))
                .andExpect(status().isNotFound());

        // Org A can inspect its own checkout session status
        mockMvc.perform(get("/api/v1/billing/payment-status")
                        .param("sessionId", "cs_test_alpha_pro")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("PENDING"));

        // Invalid Stripe webhook signature returns 400
        when(stripeGateway.parseAndVerifyWebhook(eq("bad-payload"), eq("bad-sig")))
                .thenThrow(new BadRequestException("Invalid Stripe webhook signature"));

        mockMvc.perform(post("/api/v1/billing/webhook")
                        .header("Stripe-Signature", "bad-sig")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("bad-payload"))
                .andExpect(status().isBadRequest());

        // Verified Stripe checkout.session.completed webhook activates PROFESSIONAL
        Instant periodEnd = Instant.now().plus(30, ChronoUnit.DAYS);
        when(stripeGateway.parseAndVerifyWebhook(eq("valid-webhook-payload"), eq("valid-sig"))).thenReturn(
                new StripeGateway.ParsedStripeEvent(
                        "evt_alpha_checkout",
                        "checkout.session.completed",
                        "cs_test_alpha_pro",
                        "cus_alpha_1",
                        "sub_alpha_1",
                        null,
                        "pi_alpha_1",
                        null,
                        "paid",
                        null,
                        null,
                        99900L,
                        "INR",
                        orgAId,
                        SubscriptionPlan.PROFESSIONAL,
                        null,
                        null,
                        Instant.now(),
                        periodEnd
                )
        );

        mockMvc.perform(post("/api/v1/billing/webhook")
                        .header("Stripe-Signature", "valid-sig")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("valid-webhook-payload"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.duplicate").value(false));

        // Duplicate webhook is ignored idempotently
        mockMvc.perform(post("/api/v1/billing/webhook")
                        .header("Stripe-Signature", "valid-sig")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("valid-webhook-payload"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.duplicate").value(true));

        // Org A now has PROFESSIONAL plan and can create a 3rd project!
        mockMvc.perform(get("/api/v1/billing/subscription")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plan").value("PROFESSIONAL"))
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        createProject(ownerAToken, "Project 3", "P3");

        // Org B remains on FREE plan with its own isolated billing history
        mockMvc.perform(get("/api/v1/billing/subscription")
                        .header("Authorization", "Bearer " + ownerBToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plan").value("FREE"));

        mockMvc.perform(get("/api/v1/billing/history")
                        .header("Authorization", "Bearer " + ownerBToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        // Downgrade to FREE is blocked while Org A has 3 active projects
        mockMvc.perform(post("/api/v1/billing/subscription/change-plan")
                        .header("Authorization", "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetPlan", "FREE"))))
                .andExpect(status().isBadRequest());

        // Cancel at period end and reactivate
        when(stripeGateway.cancelSubscription("sub_alpha_1", false)).thenReturn(
                new StripeGateway.RemoteSubscriptionSnapshot(
                        "sub_alpha_1", "cus_alpha_1", "price_pro", "active", true,
                        null, null, Instant.now(), periodEnd
                )
        );
        when(stripeGateway.reactivateSubscription("sub_alpha_1")).thenReturn(
                new StripeGateway.RemoteSubscriptionSnapshot(
                        "sub_alpha_1", "cus_alpha_1", "price_pro", "active", false,
                        null, null, Instant.now(), periodEnd
                )
        );

        mockMvc.perform(post("/api/v1/billing/subscription/cancel")
                        .header("Authorization", "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("immediate", false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cancelAtPeriodEnd").value(true));

        mockMvc.perform(post("/api/v1/billing/subscription/reactivate")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cancelAtPeriodEnd").value(false));

        // Billing history for Org A reflects checkout, webhook completion, cancellation, reactivation
        mockMvc.perform(get("/api/v1/billing/history")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(4));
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

    private void createProject(String token, String name, String code) throws Exception {
        mockMvc.perform(post("/api/v1/projects")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", name,
                                "code", code,
                                "status", "ACTIVE"
                        ))))
                .andExpect(status().isCreated());
    }
}
