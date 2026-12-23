package com.flowsuite.service;

import com.flowsuite.config.StripeProperties;
import com.flowsuite.dto.CancelSubscriptionRequest;
import com.flowsuite.dto.ChangePlanRequest;
import com.flowsuite.dto.CheckoutSessionResponse;
import com.flowsuite.dto.CreateCheckoutSessionRequest;
import com.flowsuite.dto.PlanResponse;
import com.flowsuite.dto.SubscriptionResponse;
import com.flowsuite.dto.WebhookAckResponse;
import com.flowsuite.entity.BillingHistory;
import com.flowsuite.entity.Organization;
import com.flowsuite.entity.StripeWebhookEvent;
import com.flowsuite.entity.Subscription;
import com.flowsuite.entity.User;
import com.flowsuite.enums.PaymentStatus;
import com.flowsuite.enums.Role;
import com.flowsuite.enums.SubscriptionPlan;
import com.flowsuite.enums.SubscriptionStatus;
import com.flowsuite.exception.BadRequestException;
import com.flowsuite.repository.BillingHistoryRepository;
import com.flowsuite.repository.OrganizationRepository;
import com.flowsuite.repository.ProjectRepository;
import com.flowsuite.repository.StripeWebhookEventRepository;
import com.flowsuite.repository.SubscriptionRepository;
import com.flowsuite.repository.UserRepository;
import com.flowsuite.security.UserPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SubscriptionServiceTest {

    @Mock
    private SubscriptionRepository subscriptionRepository;
    @Mock
    private BillingHistoryRepository billingHistoryRepository;
    @Mock
    private StripeWebhookEventRepository stripeWebhookEventRepository;
    @Mock
    private OrganizationRepository organizationRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private StripeGateway stripeGateway;
    @Mock
    private AuditLogService auditLogService;
    @Mock
    private UsageTrackingService usageTrackingService;
    @Mock
    private NotificationService notificationService;

    private StripeProperties stripeProperties;

    @InjectMocks
    private SubscriptionService subscriptionService;

    private Organization organization;
    private User owner;
    private Subscription subscription;

    @BeforeEach
    void setUp() {
        stripeProperties = new StripeProperties();
        stripeProperties.setCurrency("inr");
        stripeProperties.setTrialDays(14);
        stripeProperties.setPublishableKey("pk_test_123");

        subscriptionService = new SubscriptionService(
                subscriptionRepository,
                billingHistoryRepository,
                stripeWebhookEventRepository,
                organizationRepository,
                userRepository,
                projectRepository,
                stripeGateway,
                stripeProperties,
                auditLogService,
                usageTrackingService,
                notificationService
        );

        organization = Organization.builder()
                .id(1L)
                .name("Acme Corp")
                .slug("acme-corp")
                .plan(SubscriptionPlan.FREE)
                .active(true)
                .build();

        owner = User.builder()
                .id(10L)
                .organization(organization)
                .fullName("Owner One")
                .email("owner@acme.com")
                .passwordHash("hash")
                .role(Role.OWNER)
                .active(true)
                .build();

        subscription = Subscription.builder()
                .id(100L)
                .organization(organization)
                .plan(SubscriptionPlan.FREE)
                .status(SubscriptionStatus.ACTIVE)
                .currency("INR")
                .amountMinorUnits(0L)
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
    void getAvailablePlansReturnsAllFourPlansWithPricingAndLimits() {
        List<PlanResponse> plans = subscriptionService.getAvailablePlans();

        assertThat(plans).hasSize(4);
        assertThat(plans).extracting(PlanResponse::plan).containsExactly(
                SubscriptionPlan.FREE,
                SubscriptionPlan.STARTER,
                SubscriptionPlan.PROFESSIONAL,
                SubscriptionPlan.ENTERPRISE
        );
        assertThat(plans.get(1).monthlyPriceInr()).isEqualTo(499L);
        assertThat(plans.get(2).monthlyPriceInr()).isEqualTo(999L);
        assertThat(plans.get(3).monthlyPriceInr()).isEqualTo(2499L);
    }

    @Test
    void createCheckoutSessionRejectsFreePlan() {
        assertThatThrownBy(() -> subscriptionService.createCheckoutSession(
                new CreateCheckoutSessionRequest(SubscriptionPlan.FREE, false, null, null)))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void createCheckoutSessionCallsGatewayAndPersistsPendingBillingHistory() {
        when(organizationRepository.findById(1L)).thenReturn(Optional.of(organization));
        when(userRepository.findByIdAndOrganizationId(10L, 1L)).thenReturn(Optional.of(owner));
        when(subscriptionRepository.findByOrganizationId(1L)).thenReturn(Optional.of(subscription));
        when(stripeGateway.createCheckoutSession(any())).thenReturn(
                new StripeGateway.CheckoutSessionResult(
                        "cs_test_999",
                        "https://checkout.stripe.com/pay/cs_test_999",
                        "unpaid",
                        null,
                        null,
                        1L,
                        SubscriptionPlan.PROFESSIONAL
                )
        );

        CheckoutSessionResponse response = subscriptionService.createCheckoutSession(
                new CreateCheckoutSessionRequest(SubscriptionPlan.PROFESSIONAL, true, null, null)
        );

        assertThat(response.sessionId()).isEqualTo("cs_test_999");
        assertThat(response.checkoutUrl()).contains("cs_test_999");
        assertThat(response.publishableKey()).isEqualTo("pk_test_123");
        assertThat(response.paymentStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(response.trialDays()).isEqualTo(14);
        verify(billingHistoryRepository).save(any(BillingHistory.class));
    }

    @Test
    void changePlanDowngradeRejectsWhenActiveProjectsExceedTargetLimit() {
        organization.setPlan(SubscriptionPlan.PROFESSIONAL);
        subscription.setPlan(SubscriptionPlan.PROFESSIONAL);

        when(subscriptionRepository.findByOrganizationId(1L)).thenReturn(Optional.of(subscription));
        when(userRepository.countByOrganizationIdAndActiveTrue(1L)).thenReturn(1L);
        when(projectRepository.countByOrganizationId(1L)).thenReturn(5L);

        assertThatThrownBy(() -> subscriptionService.changePlan(new ChangePlanRequest(SubscriptionPlan.FREE, false)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("5 projects");
    }

    @Test
    void changePlanStartsTrialAndSyncsOrganization() {
        when(subscriptionRepository.findByOrganizationId(1L)).thenReturn(Optional.of(subscription));
        when(subscriptionRepository.save(any(Subscription.class))).thenAnswer(inv -> inv.getArgument(0));
        when(organizationRepository.save(any(Organization.class))).thenAnswer(inv -> inv.getArgument(0));

        SubscriptionResponse response = subscriptionService.changePlan(
                new ChangePlanRequest(SubscriptionPlan.ENTERPRISE, true)
        );

        assertThat(response.plan()).isEqualTo(SubscriptionPlan.ENTERPRISE);
        assertThat(response.status()).isEqualTo(SubscriptionStatus.TRIALING);
        assertThat(response.trialEndAt()).isNotNull();
        assertThat(organization.getPlan()).isEqualTo(SubscriptionPlan.ENTERPRISE);
    }

    @Test
    void cancelAtPeriodEndAndReactivateFlowWorks() {
        Instant periodEnd = Instant.now().plus(20, ChronoUnit.DAYS);
        organization.setPlan(SubscriptionPlan.STARTER);
        subscription.setPlan(SubscriptionPlan.STARTER);
        subscription.setStripeSubscriptionId("sub_123");
        subscription.setCurrentPeriodEnd(periodEnd);
        subscription.setRenewalDate(periodEnd);

        when(subscriptionRepository.findByOrganizationId(1L)).thenReturn(Optional.of(subscription));
        when(stripeGateway.cancelSubscription("sub_123", false)).thenReturn(
                new StripeGateway.RemoteSubscriptionSnapshot(
                        "sub_123", "cus_123", "price_123", "active", true,
                        null, null, Instant.now(), periodEnd
                )
        );
        when(stripeGateway.reactivateSubscription("sub_123")).thenReturn(
                new StripeGateway.RemoteSubscriptionSnapshot(
                        "sub_123", "cus_123", "price_123", "active", false,
                        null, null, Instant.now(), periodEnd
                )
        );
        when(subscriptionRepository.save(any(Subscription.class))).thenAnswer(inv -> inv.getArgument(0));
        when(organizationRepository.save(any(Organization.class))).thenAnswer(inv -> inv.getArgument(0));

        SubscriptionResponse canceled = subscriptionService.cancelSubscription(new CancelSubscriptionRequest(false));
        assertThat(canceled.cancelAtPeriodEnd()).isTrue();
        assertThat(canceled.renewalDate()).isNull();
        assertThat(canceled.plan()).isEqualTo(SubscriptionPlan.STARTER);

        SubscriptionResponse reactivated = subscriptionService.reactivateSubscription();
        assertThat(reactivated.cancelAtPeriodEnd()).isFalse();
        assertThat(reactivated.renewalDate()).isEqualTo(periodEnd);
    }

    @Test
    void handleStripeWebhookProcessesCheckoutCompletedAndIgnoresDuplicate() {
        StripeGateway.ParsedStripeEvent parsedEvent = new StripeGateway.ParsedStripeEvent(
                "evt_100",
                "checkout.session.completed",
                "cs_100",
                "cus_100",
                "sub_100",
                null,
                "pi_100",
                null,
                "paid",
                null,
                null,
                99900L,
                "INR",
                1L,
                SubscriptionPlan.PROFESSIONAL,
                null,
                null,
                null,
                null
        );

        when(stripeGateway.parseAndVerifyWebhook("raw-payload", "sig")).thenReturn(parsedEvent);
        when(stripeWebhookEventRepository.existsByStripeEventId("evt_100")).thenReturn(false).thenReturn(true);
        when(subscriptionRepository.findByOrganizationId(1L)).thenReturn(Optional.of(subscription));
        when(subscriptionRepository.save(any(Subscription.class))).thenAnswer(inv -> inv.getArgument(0));
        when(organizationRepository.save(any(Organization.class))).thenAnswer(inv -> inv.getArgument(0));

        WebhookAckResponse first = subscriptionService.handleStripeWebhook("raw-payload", "sig");
        assertThat(first.duplicate()).isFalse();
        assertThat(organization.getPlan()).isEqualTo(SubscriptionPlan.PROFESSIONAL);
        assertThat(subscription.getStripeSubscriptionId()).isEqualTo("sub_100");
        verify(stripeWebhookEventRepository).save(any(StripeWebhookEvent.class));

        WebhookAckResponse duplicate = subscriptionService.handleStripeWebhook("raw-payload", "sig");
        assertThat(duplicate.duplicate()).isTrue();
        verify(subscriptionRepository, org.mockito.Mockito.times(1)).save(any(Subscription.class));
    }

    @Test
    void handleStripeWebhookMarksPastDueOnInvoicePaymentFailed() {
        subscription.setPlan(SubscriptionPlan.STARTER);
        subscription.setStripeSubscriptionId("sub_fail");

        StripeGateway.ParsedStripeEvent event = new StripeGateway.ParsedStripeEvent(
                "evt_fail", "invoice.payment_failed", "in_1", "cus_1", "sub_fail", "in_1",
                null, "https://invoice.stripe.com/i/1", "open", null, null, 49900L, "INR",
                null, null, null, null, null, null
        );

        when(stripeGateway.parseAndVerifyWebhook("p", "s")).thenReturn(event);
        when(stripeWebhookEventRepository.existsByStripeEventId("evt_fail")).thenReturn(false);
        when(subscriptionRepository.findByStripeSubscriptionId("sub_fail")).thenReturn(Optional.of(subscription));
        when(subscriptionRepository.save(any(Subscription.class))).thenAnswer(inv -> inv.getArgument(0));

        subscriptionService.handleStripeWebhook("p", "s");

        assertThat(subscription.getStatus()).isEqualTo(SubscriptionStatus.PAST_DUE);
        verify(organizationRepository, never()).save(any());
    }
}
