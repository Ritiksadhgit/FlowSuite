package com.flowsuite.service;

import com.flowsuite.config.StripeProperties;
import com.flowsuite.dto.BillingHistoryResponse;
import com.flowsuite.dto.CancelSubscriptionRequest;
import com.flowsuite.dto.ChangePlanRequest;
import com.flowsuite.dto.CheckoutSessionResponse;
import com.flowsuite.dto.CreateCheckoutSessionRequest;
import com.flowsuite.dto.PagedResponse;
import com.flowsuite.dto.PaymentStatusResponse;
import com.flowsuite.dto.PlanResponse;
import com.flowsuite.dto.SubscriptionResponse;
import com.flowsuite.dto.WebhookAckResponse;
import com.flowsuite.entity.BillingHistory;
import com.flowsuite.entity.Organization;
import com.flowsuite.entity.StripeWebhookEvent;
import com.flowsuite.entity.Subscription;
import com.flowsuite.entity.User;
import com.flowsuite.enums.AuditAction;
import com.flowsuite.enums.AuditEntityType;
import com.flowsuite.enums.BillingEventType;
import com.flowsuite.enums.NotificationType;
import com.flowsuite.enums.PaymentStatus;
import com.flowsuite.enums.SubscriptionPlan;
import com.flowsuite.enums.SubscriptionStatus;
import com.flowsuite.exception.BadRequestException;
import com.flowsuite.exception.PaymentGatewayException;
import com.flowsuite.exception.ResourceNotFoundException;
import com.flowsuite.repository.BillingHistoryRepository;
import com.flowsuite.repository.OrganizationRepository;
import com.flowsuite.repository.ProjectRepository;
import com.flowsuite.repository.StripeWebhookEventRepository;
import com.flowsuite.repository.SubscriptionRepository;
import com.flowsuite.repository.UserRepository;
import com.flowsuite.security.TenantContext;
import com.flowsuite.util.PlanLimitPolicy;
import com.flowsuite.util.SortValidationUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class SubscriptionService {

    private static final int BILLING_CYCLE_DAYS = 30;
    private static final Set<String> ALLOWED_HISTORY_SORT_FIELDS = Set.of(
            "id", "createdAt", "eventType", "paymentStatus", "amountMinorUnits", "plan"
    );

    private final SubscriptionRepository subscriptionRepository;
    private final BillingHistoryRepository billingHistoryRepository;
    private final StripeWebhookEventRepository stripeWebhookEventRepository;
    private final OrganizationRepository organizationRepository;
    private final UserRepository userRepository;
    private final ProjectRepository projectRepository;
    private final StripeGateway stripeGateway;
    private final StripeProperties stripeProperties;
    private final AuditLogService auditLogService;
    private final UsageTrackingService usageTrackingService;
    private final NotificationService notificationService;

    @Transactional(readOnly = true)
    public List<PlanResponse> getAvailablePlans() {
        return Arrays.stream(SubscriptionPlan.values())
                .map(plan -> PlanResponse.from(plan, stripeProperties.getCurrency(), stripeProperties.getTrialDays()))
                .toList();
    }

    @Transactional
    public SubscriptionResponse getCurrentSubscription() {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Subscription subscription = getOrCreateOrganizationSubscription(organizationId);
        return SubscriptionResponse.from(subscription);
    }

    @Transactional
    public CheckoutSessionResponse createCheckoutSession(CreateCheckoutSessionRequest request) {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Long currentUserId = TenantContext.getCurrentUserId();

        if (!PlanLimitPolicy.isPaidPlan(request.plan())) {
            throw new BadRequestException("Free plan does not require Stripe Checkout. Use plan change instead.");
        }

        Organization organization = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));
        User actor = userRepository.findByIdAndOrganizationId(currentUserId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        Subscription subscription = getOrCreateOrganizationSubscription(organizationId);

        if (subscription.getPlan() == request.plan()
                && (subscription.getStatus() == SubscriptionStatus.ACTIVE
                    || subscription.getStatus() == SubscriptionStatus.TRIALING)) {
            throw new BadRequestException("Organization is already subscribed to the " + request.plan() + " plan");
        }

        if (PlanLimitPolicy.getTierRank(request.plan()) < PlanLimitPolicy.getTierRank(subscription.getPlan())) {
            validateUsageFitsPlan(organizationId, request.plan());
        }

        boolean startTrial = Boolean.TRUE.equals(request.startTrial());
        StripeGateway.CheckoutSessionResult result = stripeGateway.createCheckoutSession(
                new StripeGateway.CheckoutSessionCommand(
                        organization.getId(),
                        organization.getName(),
                        actor.getEmail(),
                        subscription.getStripeCustomerId(),
                        request.plan(),
                        startTrial,
                        request.successUrl(),
                        request.cancelUrl()
                )
        );

        long amount = PlanLimitPolicy.getMonthlyPriceMinorUnits(request.plan());
        String currency = stripeProperties.getCurrency().toUpperCase(Locale.ROOT);

        billingHistoryRepository.save(BillingHistory.builder()
                .organization(organization)
                .subscription(subscription)
                .eventType(BillingEventType.CHECKOUT_INITIATED)
                .plan(request.plan())
                .previousPlan(subscription.getPlan())
                .paymentStatus(PaymentStatus.PENDING)
                .amountMinorUnits(amount)
                .currency(currency)
                .stripeCheckoutSessionId(result.sessionId())
                .description("Initiated Stripe Checkout for " + request.plan() + " plan")
                .actorUserId(currentUserId)
                .build());

        auditLogService.recordCurrentActorEvent(
                AuditAction.BILLING_CHECKOUT_INITIATED,
                AuditEntityType.BILLING,
                subscription.getId(),
                "Initiated Stripe Checkout for " + request.plan() + " plan"
        );

        log.info("Created Stripe checkout sessionId={} plan={} organizationId={}",
                result.sessionId(), request.plan(), organizationId);

        return new CheckoutSessionResponse(
                result.sessionId(),
                result.checkoutUrl(),
                stripeProperties.getPublishableKey(),
                request.plan(),
                amount,
                currency,
                PaymentStatus.PENDING,
                startTrial ? stripeProperties.getTrialDays() : 0
        );
    }

    @Transactional
    public SubscriptionResponse changePlan(ChangePlanRequest request) {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Long currentUserId = TenantContext.getCurrentUserId();

        Subscription subscription = getOrCreateOrganizationSubscription(organizationId);
        Organization organization = subscription.getOrganization();
        SubscriptionPlan previousPlan = subscription.getPlan();
        SubscriptionPlan targetPlan = request.targetPlan();

        if (previousPlan == targetPlan
                && (subscription.getStatus() == SubscriptionStatus.ACTIVE
                    || subscription.getStatus() == SubscriptionStatus.TRIALING)) {
            throw new BadRequestException("Organization is already on the " + targetPlan + " plan");
        }

        boolean isUpgrade = PlanLimitPolicy.getTierRank(targetPlan) > PlanLimitPolicy.getTierRank(previousPlan);
        if (!isUpgrade) {
            validateUsageFitsPlan(organizationId, targetPlan);
        }

        Instant now = Instant.now();
        if (targetPlan == SubscriptionPlan.FREE) {
            if (StringUtils.hasText(subscription.getStripeSubscriptionId())) {
                stripeGateway.cancelSubscription(subscription.getStripeSubscriptionId(), true);
            }
            applyFreePlanState(subscription, organization, now);
        } else {
            if (StringUtils.hasText(subscription.getStripeSubscriptionId())) {
                StripeGateway.RemoteSubscriptionSnapshot snapshot =
                        stripeGateway.changeSubscriptionPlan(subscription.getStripeSubscriptionId(), targetPlan);
                applyRemoteSnapshot(subscription, snapshot, targetPlan);
            } else {
                applyLocalPaidPlanState(subscription, targetPlan, Boolean.TRUE.equals(request.startTrial()), now);
            }
            organization.setPlan(targetPlan);
        }

        Subscription saved = subscriptionRepository.save(subscription);
        organizationRepository.save(organization);
        usageTrackingService.evictOrganizationPlanCache(organizationId);

        BillingEventType eventType = resolvePlanChangeEvent(previousPlan, targetPlan, saved.getStatus());
        billingHistoryRepository.save(BillingHistory.builder()
                .organization(organization)
                .subscription(saved)
                .eventType(eventType)
                .plan(targetPlan)
                .previousPlan(previousPlan)
                .paymentStatus(targetPlan == SubscriptionPlan.FREE || saved.getStatus() == SubscriptionStatus.TRIALING
                        ? PaymentStatus.SUCCEEDED
                        : PaymentStatus.SUCCEEDED)
                .amountMinorUnits(saved.getAmountMinorUnits())
                .currency(saved.getCurrency())
                .description("Changed plan from " + previousPlan + " to " + targetPlan)
                .actorUserId(currentUserId)
                .build());

        AuditAction auditAction = switch (eventType) {
            case TRIAL_STARTED -> AuditAction.SUBSCRIPTION_TRIAL_STARTED;
            case PLAN_UPGRADED -> AuditAction.SUBSCRIPTION_UPGRADED;
            default -> AuditAction.SUBSCRIPTION_DOWNGRADED;
        };
        auditLogService.recordCurrentActorEvent(
                auditAction,
                AuditEntityType.SUBSCRIPTION,
                saved.getId(),
                "Changed plan from " + previousPlan + " to " + targetPlan
        );
        notificationService.notifyBillingEvent(
                organizationId,
                organization.getName(),
                saved.getId(),
                AuditEntityType.SUBSCRIPTION,
                NotificationType.SUBSCRIPTION_UPDATED,
                "Subscription plan updated to " + targetPlan,
                "Your workspace subscription changed from " + previousPlan + " to " + targetPlan + " (" + saved.getStatus() + ").",
                null
        );

        log.info("Changed plan {} -> {} for organizationId={}", previousPlan, targetPlan, organizationId);
        return SubscriptionResponse.from(saved);
    }

    @Transactional
    public SubscriptionResponse cancelSubscription(CancelSubscriptionRequest request) {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Long currentUserId = TenantContext.getCurrentUserId();

        Subscription subscription = getOrCreateOrganizationSubscription(organizationId);
        Organization organization = subscription.getOrganization();
        SubscriptionPlan previousPlan = subscription.getPlan();

        if (previousPlan == SubscriptionPlan.FREE) {
            throw new BadRequestException("Free plan cannot be canceled");
        }
        if (subscription.getStatus() == SubscriptionStatus.CANCELED) {
            throw new BadRequestException("Subscription is already canceled");
        }

        boolean immediate = request != null && Boolean.TRUE.equals(request.immediate());
        Instant now = Instant.now();

        if (StringUtils.hasText(subscription.getStripeSubscriptionId())) {
            StripeGateway.RemoteSubscriptionSnapshot snapshot =
                    stripeGateway.cancelSubscription(subscription.getStripeSubscriptionId(), immediate);
            applyRemoteSnapshot(subscription, snapshot, immediate ? SubscriptionPlan.FREE : previousPlan);
        }

        if (immediate) {
            subscription.setPlan(SubscriptionPlan.FREE);
            subscription.setStatus(SubscriptionStatus.CANCELED);
            subscription.setCanceledAt(now);
            subscription.setCancelAtPeriodEnd(false);
            subscription.setRenewalDate(null);
            subscription.setAmountMinorUnits(0L);
            subscription.setStripeSubscriptionId(null);
            subscription.setStripePriceId(null);
            organization.setPlan(SubscriptionPlan.FREE);
        } else {
            subscription.setCancelAtPeriodEnd(true);
            subscription.setCanceledAt(now);
            subscription.setRenewalDate(null);
        }

        Subscription saved = subscriptionRepository.save(subscription);
        organizationRepository.save(organization);
        usageTrackingService.evictOrganizationPlanCache(organizationId);

        String cancelDescription = immediate
                ? "Subscription canceled immediately; reverted to FREE plan"
                : "Subscription scheduled for cancellation at period end";

        billingHistoryRepository.save(BillingHistory.builder()
                .organization(organization)
                .subscription(saved)
                .eventType(BillingEventType.SUBSCRIPTION_CANCELED)
                .plan(saved.getPlan())
                .previousPlan(previousPlan)
                .paymentStatus(PaymentStatus.CANCELED)
                .amountMinorUnits(0L)
                .currency(saved.getCurrency())
                .description(cancelDescription)
                .actorUserId(currentUserId)
                .build());

        auditLogService.recordCurrentActorEvent(
                AuditAction.SUBSCRIPTION_CANCELED,
                AuditEntityType.SUBSCRIPTION,
                saved.getId(),
                cancelDescription
        );
        notificationService.notifyBillingEvent(
                organizationId,
                organization.getName(),
                saved.getId(),
                AuditEntityType.SUBSCRIPTION,
                NotificationType.SUBSCRIPTION_CANCELED,
                "Subscription canceled",
                cancelDescription,
                null
        );

        log.info("Canceled subscription immediate={} organizationId={}", immediate, organizationId);
        return SubscriptionResponse.from(saved);
    }

    @Transactional
    public SubscriptionResponse reactivateSubscription() {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Long currentUserId = TenantContext.getCurrentUserId();

        Subscription subscription = getOrCreateOrganizationSubscription(organizationId);
        Organization organization = subscription.getOrganization();

        if (subscription.getPlan() == SubscriptionPlan.FREE
                || subscription.getStatus() == SubscriptionStatus.CANCELED
                || !subscription.isCancelAtPeriodEnd()) {
            throw new BadRequestException("Only an active subscription scheduled for cancellation can be reactivated");
        }

        if (StringUtils.hasText(subscription.getStripeSubscriptionId())) {
            StripeGateway.RemoteSubscriptionSnapshot snapshot =
                    stripeGateway.reactivateSubscription(subscription.getStripeSubscriptionId());
            applyRemoteSnapshot(subscription, snapshot, subscription.getPlan());
        }

        subscription.setCancelAtPeriodEnd(false);
        subscription.setCanceledAt(null);
        subscription.setRenewalDate(subscription.getCurrentPeriodEnd());

        Subscription saved = subscriptionRepository.save(subscription);
        usageTrackingService.evictOrganizationPlanCache(organizationId);
        billingHistoryRepository.save(BillingHistory.builder()
                .organization(organization)
                .subscription(saved)
                .eventType(BillingEventType.SUBSCRIPTION_REACTIVATED)
                .plan(saved.getPlan())
                .previousPlan(saved.getPlan())
                .paymentStatus(PaymentStatus.SUCCEEDED)
                .amountMinorUnits(saved.getAmountMinorUnits())
                .currency(saved.getCurrency())
                .description("Subscription reactivated prior to period end")
                .actorUserId(currentUserId)
                .build());

        auditLogService.recordCurrentActorEvent(
                AuditAction.SUBSCRIPTION_REACTIVATED,
                AuditEntityType.SUBSCRIPTION,
                saved.getId(),
                "Subscription reactivated prior to period end"
        );

        log.info("Reactivated subscription organizationId={}", organizationId);
        return SubscriptionResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public PagedResponse<BillingHistoryResponse> getBillingHistory(Pageable pageable) {
        SortValidationUtil.validateSort(pageable, ALLOWED_HISTORY_SORT_FIELDS);
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Page<BillingHistory> page = billingHistoryRepository.findAllByOrganizationId(organizationId, pageable);
        return PagedResponse.from(page.map(BillingHistoryResponse::from));
    }

    @Transactional
    public PaymentStatusResponse getPaymentStatus(String sessionId) {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Subscription subscription = getOrCreateOrganizationSubscription(organizationId);

        if (StringUtils.hasText(sessionId)) {
            BillingHistory localRecord = billingHistoryRepository
                    .findFirstByOrganizationIdAndStripeCheckoutSessionIdOrderByCreatedAtDesc(organizationId, sessionId.trim())
                    .orElseThrow(() -> new ResourceNotFoundException("Checkout session not found"));

            boolean verifiedWithStripe = false;
            PaymentStatus resolvedStatus = localRecord.getPaymentStatus();
            String message = "Payment status loaded from verified organization billing record";

            if (StringUtils.hasText(stripeProperties.getSecretKey())) {
                StripeGateway.CheckoutSessionResult remote = stripeGateway.retrieveCheckoutSession(sessionId.trim());
                if (remote.organizationId() != null && !remote.organizationId().equals(organizationId)) {
                    throw new ResourceNotFoundException("Checkout session not found");
                }
                verifiedWithStripe = true;
                resolvedStatus = mapStripePaymentStatus(remote.paymentStatus());
                message = "Payment status verified with Stripe";
            }

            return new PaymentStatusResponse(
                    organizationId,
                    subscription.getPlan(),
                    subscription.getStatus(),
                    resolvedStatus,
                    localRecord.getStripeCheckoutSessionId(),
                    localRecord.getAmountMinorUnits(),
                    localRecord.getCurrency(),
                    verifiedWithStripe,
                    message,
                    Instant.now()
            );
        }

        Optional<BillingHistory> latest = billingHistoryRepository.findFirstByOrganizationIdOrderByCreatedAtDesc(organizationId);
        return new PaymentStatusResponse(
                organizationId,
                subscription.getPlan(),
                subscription.getStatus(),
                latest.map(BillingHistory::getPaymentStatus).orElse(PaymentStatus.SUCCEEDED),
                latest.map(BillingHistory::getStripeCheckoutSessionId).orElse(null),
                latest.map(BillingHistory::getAmountMinorUnits).orElse(subscription.getAmountMinorUnits()),
                subscription.getCurrency(),
                false,
                "Latest workspace payment status",
                Instant.now()
        );
    }

    @Transactional
    public WebhookAckResponse handleStripeWebhook(String payload, String signatureHeader) {
        StripeGateway.ParsedStripeEvent event = stripeGateway.parseAndVerifyWebhook(payload, signatureHeader);

        if (stripeWebhookEventRepository.existsByStripeEventId(event.eventId())) {
            log.info("Ignoring duplicate Stripe webhook eventId={} type={}", event.eventId(), event.eventType());
            return new WebhookAckResponse(true, event.eventId(), event.eventType(), true, "Duplicate event ignored");
        }

        Long resolvedOrgId = processVerifiedEvent(event);

        stripeWebhookEventRepository.save(StripeWebhookEvent.builder()
                .stripeEventId(event.eventId())
                .eventType(event.eventType())
                .organizationId(resolvedOrgId)
                .processed(true)
                .processedAt(Instant.now())
                .summary("Processed " + event.eventType())
                .build());

        return new WebhookAckResponse(true, event.eventId(), event.eventType(), false, "Webhook processed");
    }

    private Long processVerifiedEvent(StripeGateway.ParsedStripeEvent event) {
        return switch (event.eventType()) {
            case "checkout.session.completed" -> handleCheckoutSessionCompleted(event);
            case "invoice.payment_succeeded", "invoice.paid" -> handleInvoicePaymentSucceeded(event);
            case "invoice.payment_failed" -> handleInvoicePaymentFailed(event);
            case "customer.subscription.updated" -> handleRemoteSubscriptionUpdated(event);
            case "customer.subscription.deleted" -> handleRemoteSubscriptionDeleted(event);
            default -> {
                log.info("Received unhandled Stripe event type={} eventId={}", event.eventType(), event.eventId());
                yield event.organizationId();
            }
        };
    }

    private Long handleCheckoutSessionCompleted(StripeGateway.ParsedStripeEvent event) {
        if (event.organizationId() == null) {
            throw new BadRequestException("Stripe checkout session is missing organizationId metadata");
        }
        Subscription subscription = getOrCreateOrganizationSubscription(event.organizationId());
        Organization organization = subscription.getOrganization();
        SubscriptionPlan previousPlan = subscription.getPlan();
        SubscriptionPlan newPlan = event.plan() != null ? event.plan() : previousPlan;

        if (StringUtils.hasText(event.stripeCustomerId())) {
            subscription.setStripeCustomerId(event.stripeCustomerId());
        }
        if (StringUtils.hasText(event.stripeSubscriptionId())) {
            subscription.setStripeSubscriptionId(event.stripeSubscriptionId());
        }

        PaymentStatus paymentStatus = mapStripePaymentStatus(event.paymentStatus());
        if (paymentStatus == PaymentStatus.SUCCEEDED || "no_payment_required".equalsIgnoreCase(event.paymentStatus())) {
            Instant now = Instant.now();
            subscription.setPlan(newPlan);
            subscription.setStatus("no_payment_required".equalsIgnoreCase(event.paymentStatus())
                    ? SubscriptionStatus.TRIALING
                    : SubscriptionStatus.ACTIVE);
            subscription.setCancelAtPeriodEnd(false);
            subscription.setCanceledAt(null);
            subscription.setAmountMinorUnits(PlanLimitPolicy.getMonthlyPriceMinorUnits(newPlan));
            if (subscription.getCurrentPeriodStart() == null) {
                subscription.setCurrentPeriodStart(now);
            }
            if (subscription.getCurrentPeriodEnd() == null) {
                Instant periodEnd = now.plus(BILLING_CYCLE_DAYS, ChronoUnit.DAYS);
                subscription.setCurrentPeriodEnd(periodEnd);
                subscription.setRenewalDate(periodEnd);
            }
            organization.setPlan(newPlan);
        }

        Subscription saved = subscriptionRepository.save(subscription);
        organizationRepository.save(organization);
        usageTrackingService.evictOrganizationPlanCache(organization.getId());

        billingHistoryRepository.save(BillingHistory.builder()
                .organization(organization)
                .subscription(saved)
                .eventType(BillingEventType.CHECKOUT_COMPLETED)
                .plan(newPlan)
                .previousPlan(previousPlan)
                .paymentStatus(PaymentStatus.SUCCEEDED)
                .amountMinorUnits(event.amountMinorUnits() != null
                        ? event.amountMinorUnits()
                        : PlanLimitPolicy.getMonthlyPriceMinorUnits(newPlan))
                .currency(event.currency())
                .stripeCheckoutSessionId(event.stripeObjectId())
                .stripePaymentIntentId(event.stripePaymentIntentId())
                .description("Checkout completed via verified Stripe webhook for " + newPlan + " plan")
                .build());

        auditLogService.recordEvent(
                organization.getId(),
                null,
                null,
                AuditAction.BILLING_CHECKOUT_COMPLETED,
                AuditEntityType.BILLING,
                saved.getId(),
                "Checkout completed via verified Stripe webhook for " + newPlan + " plan"
        );
        notificationService.notifyBillingEvent(
                organization.getId(),
                organization.getName(),
                saved.getId(),
                AuditEntityType.BILLING,
                NotificationType.SUBSCRIPTION_UPDATED,
                "Subscription activated: " + newPlan,
                "Payment checkout completed and your workspace is now on the " + newPlan + " plan.",
                "stripe:" + event.eventId()
        );

        log.info("Processed checkout.session.completed eventId={} orgId={} plan={}",
                event.eventId(), organization.getId(), newPlan);
        return organization.getId();
    }

    private Long handleInvoicePaymentSucceeded(StripeGateway.ParsedStripeEvent event) {
        Subscription subscription = resolveSubscriptionFromEvent(event).orElse(null);
        if (subscription == null) {
            return event.organizationId();
        }
        Organization organization = subscription.getOrganization();
        subscription.setStatus(SubscriptionStatus.ACTIVE);
        if (event.currentPeriodStart() != null) {
            subscription.setCurrentPeriodStart(event.currentPeriodStart());
        }
        if (event.currentPeriodEnd() != null) {
            subscription.setCurrentPeriodEnd(event.currentPeriodEnd());
            subscription.setRenewalDate(subscription.isCancelAtPeriodEnd() ? null : event.currentPeriodEnd());
        }

        Subscription saved = subscriptionRepository.save(subscription);
        billingHistoryRepository.save(BillingHistory.builder()
                .organization(organization)
                .subscription(saved)
                .eventType(BillingEventType.PAYMENT_SUCCEEDED)
                .plan(saved.getPlan())
                .previousPlan(saved.getPlan())
                .paymentStatus(PaymentStatus.SUCCEEDED)
                .amountMinorUnits(event.amountMinorUnits() != null ? event.amountMinorUnits() : saved.getAmountMinorUnits())
                .currency(event.currency())
                .stripeInvoiceId(event.stripeInvoiceId())
                .hostedInvoiceUrl(event.hostedInvoiceUrl())
                .description("Invoice payment succeeded via Stripe webhook")
                .build());

        auditLogService.recordEvent(
                organization.getId(),
                null,
                null,
                AuditAction.BILLING_PAYMENT_SUCCEEDED,
                AuditEntityType.BILLING,
                saved.getId(),
                "Invoice payment succeeded via Stripe webhook for plan " + saved.getPlan()
        );
        notificationService.notifyBillingEvent(
                organization.getId(),
                organization.getName(),
                saved.getId(),
                AuditEntityType.BILLING,
                NotificationType.PAYMENT_SUCCEEDED,
                "Payment succeeded",
                "Invoice payment succeeded for your " + saved.getPlan() + " plan.",
                "stripe:" + event.eventId()
        );
        return organization.getId();
    }

    private Long handleInvoicePaymentFailed(StripeGateway.ParsedStripeEvent event) {
        Subscription subscription = resolveSubscriptionFromEvent(event).orElse(null);
        if (subscription == null) {
            return event.organizationId();
        }
        Organization organization = subscription.getOrganization();
        subscription.setStatus(SubscriptionStatus.PAST_DUE);

        Subscription saved = subscriptionRepository.save(subscription);
        billingHistoryRepository.save(BillingHistory.builder()
                .organization(organization)
                .subscription(saved)
                .eventType(BillingEventType.PAYMENT_FAILED)
                .plan(saved.getPlan())
                .previousPlan(saved.getPlan())
                .paymentStatus(PaymentStatus.FAILED)
                .amountMinorUnits(event.amountMinorUnits() != null ? event.amountMinorUnits() : saved.getAmountMinorUnits())
                .currency(event.currency())
                .stripeInvoiceId(event.stripeInvoiceId())
                .hostedInvoiceUrl(event.hostedInvoiceUrl())
                .description("Invoice payment failed via Stripe webhook")
                .build());

        auditLogService.recordEvent(
                organization.getId(),
                null,
                null,
                AuditAction.BILLING_PAYMENT_FAILED,
                AuditEntityType.BILLING,
                saved.getId(),
                "Invoice payment failed via Stripe webhook; status set to PAST_DUE"
        );
        notificationService.notifyBillingEvent(
                organization.getId(),
                organization.getName(),
                saved.getId(),
                AuditEntityType.BILLING,
                NotificationType.PAYMENT_FAILED,
                "Payment failed",
                "Invoice payment failed for your " + saved.getPlan() + " plan. Please update your billing method.",
                "stripe:" + event.eventId()
        );
        return organization.getId();
    }

    private Long handleRemoteSubscriptionUpdated(StripeGateway.ParsedStripeEvent event) {
        Subscription subscription = resolveSubscriptionFromEvent(event).orElse(null);
        if (subscription == null) {
            return event.organizationId();
        }
        Organization organization = subscription.getOrganization();
        SubscriptionPlan targetPlan = event.plan() != null ? event.plan() : subscription.getPlan();

        if (StringUtils.hasText(event.stripeCustomerId())) {
            subscription.setStripeCustomerId(event.stripeCustomerId());
        }
        if (StringUtils.hasText(event.stripeSubscriptionId())) {
            subscription.setStripeSubscriptionId(event.stripeSubscriptionId());
        }
        if (event.subscriptionStatus() != null) {
            subscription.setStatus(mapStripeSubscriptionStatus(event.subscriptionStatus()));
        }
        if (event.cancelAtPeriodEnd() != null) {
            subscription.setCancelAtPeriodEnd(event.cancelAtPeriodEnd());
        }
        if (event.trialStartAt() != null) {
            subscription.setTrialStartAt(event.trialStartAt());
        }
        if (event.trialEndAt() != null) {
            subscription.setTrialEndAt(event.trialEndAt());
        }
        if (event.currentPeriodStart() != null) {
            subscription.setCurrentPeriodStart(event.currentPeriodStart());
        }
        if (event.currentPeriodEnd() != null) {
            subscription.setCurrentPeriodEnd(event.currentPeriodEnd());
            subscription.setRenewalDate(subscription.isCancelAtPeriodEnd() ? null : event.currentPeriodEnd());
        }

        subscription.setPlan(targetPlan);
        subscription.setAmountMinorUnits(PlanLimitPolicy.getMonthlyPriceMinorUnits(targetPlan));
        organization.setPlan(targetPlan);

        subscriptionRepository.save(subscription);
        organizationRepository.save(organization);
        usageTrackingService.evictOrganizationPlanCache(organization.getId());
        return organization.getId();
    }

    private Long handleRemoteSubscriptionDeleted(StripeGateway.ParsedStripeEvent event) {
        Subscription subscription = resolveSubscriptionFromEvent(event).orElse(null);
        if (subscription == null) {
            return event.organizationId();
        }
        Organization organization = subscription.getOrganization();
        SubscriptionPlan previousPlan = subscription.getPlan();

        subscription.setPlan(SubscriptionPlan.FREE);
        subscription.setStatus(SubscriptionStatus.CANCELED);
        subscription.setCanceledAt(Instant.now());
        subscription.setCancelAtPeriodEnd(false);
        subscription.setRenewalDate(null);
        subscription.setAmountMinorUnits(0L);
        subscription.setStripeSubscriptionId(null);
        subscription.setStripePriceId(null);
        organization.setPlan(SubscriptionPlan.FREE);

        Subscription saved = subscriptionRepository.save(subscription);
        organizationRepository.save(organization);
        usageTrackingService.evictOrganizationPlanCache(organization.getId());

        billingHistoryRepository.save(BillingHistory.builder()
                .organization(organization)
                .subscription(saved)
                .eventType(BillingEventType.SUBSCRIPTION_CANCELED)
                .plan(SubscriptionPlan.FREE)
                .previousPlan(previousPlan)
                .paymentStatus(PaymentStatus.CANCELED)
                .amountMinorUnits(0L)
                .currency(saved.getCurrency())
                .description("Stripe subscription deleted; reverted to FREE plan")
                .build());

        auditLogService.recordEvent(
                organization.getId(),
                null,
                null,
                AuditAction.SUBSCRIPTION_CANCELED,
                AuditEntityType.SUBSCRIPTION,
                saved.getId(),
                "Stripe subscription deleted; reverted from " + previousPlan + " to FREE plan"
        );
        notificationService.notifyBillingEvent(
                organization.getId(),
                organization.getName(),
                saved.getId(),
                AuditEntityType.SUBSCRIPTION,
                NotificationType.SUBSCRIPTION_CANCELED,
                "Subscription canceled",
                "Your paid subscription was canceled and your workspace reverted from " + previousPlan + " to FREE.",
                "stripe:" + event.eventId()
        );
        return organization.getId();
    }

    private Optional<Subscription> resolveSubscriptionFromEvent(StripeGateway.ParsedStripeEvent event) {
        if (StringUtils.hasText(event.stripeSubscriptionId())) {
            Optional<Subscription> bySub = subscriptionRepository.findByStripeSubscriptionId(event.stripeSubscriptionId());
            if (bySub.isPresent()) {
                return bySub;
            }
        }
        if (StringUtils.hasText(event.stripeCustomerId())) {
            Optional<Subscription> byCustomer = subscriptionRepository.findByStripeCustomerId(event.stripeCustomerId());
            if (byCustomer.isPresent()) {
                return byCustomer;
            }
        }
        if (event.organizationId() != null) {
            return Optional.of(getOrCreateOrganizationSubscription(event.organizationId()));
        }
        return Optional.empty();
    }

    private Subscription getOrCreateOrganizationSubscription(Long organizationId) {
        return subscriptionRepository.findByOrganizationId(organizationId)
                .orElseGet(() -> {
                    Organization organization = organizationRepository.findById(organizationId)
                            .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));
                    Subscription created = Subscription.builder()
                            .organization(organization)
                            .plan(organization.getPlan())
                            .status(SubscriptionStatus.ACTIVE)
                            .amountMinorUnits(PlanLimitPolicy.getMonthlyPriceMinorUnits(organization.getPlan()))
                            .currency(stripeProperties.getCurrency().toUpperCase(Locale.ROOT))
                            .currentPeriodStart(Instant.now())
                            .build();
                    return subscriptionRepository.save(created);
                });
    }

    private void validateUsageFitsPlan(Long organizationId, SubscriptionPlan targetPlan) {
        long activeSeats = userRepository.countByOrganizationIdAndActiveTrue(organizationId);
        int maxSeats = PlanLimitPolicy.getMaxSeats(targetPlan);
        if (activeSeats > maxSeats) {
            throw new BadRequestException(
                    "Cannot move to " + targetPlan + " plan: workspace currently has " + activeSeats
                            + " active seats, exceeding the limit of " + maxSeats
            );
        }

        long activeProjects = projectRepository.countByOrganizationId(organizationId);
        int maxProjects = PlanLimitPolicy.getMaxProjects(targetPlan);
        if (activeProjects > maxProjects) {
            throw new BadRequestException(
                    "Cannot move to " + targetPlan + " plan: workspace currently has " + activeProjects
                            + " projects, exceeding the limit of " + maxProjects
            );
        }
    }

    private void applyFreePlanState(Subscription subscription, Organization organization, Instant now) {
        subscription.setPlan(SubscriptionPlan.FREE);
        subscription.setStatus(SubscriptionStatus.ACTIVE);
        subscription.setStripeSubscriptionId(null);
        subscription.setStripePriceId(null);
        subscription.setTrialStartAt(null);
        subscription.setTrialEndAt(null);
        subscription.setCurrentPeriodStart(now);
        subscription.setCurrentPeriodEnd(null);
        subscription.setRenewalDate(null);
        subscription.setCanceledAt(null);
        subscription.setCancelAtPeriodEnd(false);
        subscription.setAmountMinorUnits(0L);
        organization.setPlan(SubscriptionPlan.FREE);
    }

    private void applyLocalPaidPlanState(
            Subscription subscription,
            SubscriptionPlan targetPlan,
            boolean startTrial,
            Instant now
    ) {
        subscription.setPlan(targetPlan);
        subscription.setAmountMinorUnits(PlanLimitPolicy.getMonthlyPriceMinorUnits(targetPlan));
        subscription.setCancelAtPeriodEnd(false);
        subscription.setCanceledAt(null);
        subscription.setCurrentPeriodStart(now);

        if (startTrial && stripeProperties.getTrialDays() > 0) {
            Instant trialEnd = now.plus(stripeProperties.getTrialDays(), ChronoUnit.DAYS);
            subscription.setStatus(SubscriptionStatus.TRIALING);
            subscription.setTrialStartAt(now);
            subscription.setTrialEndAt(trialEnd);
            subscription.setCurrentPeriodEnd(trialEnd);
            subscription.setRenewalDate(trialEnd);
        } else {
            Instant periodEnd = now.plus(BILLING_CYCLE_DAYS, ChronoUnit.DAYS);
            subscription.setStatus(SubscriptionStatus.ACTIVE);
            subscription.setTrialStartAt(null);
            subscription.setTrialEndAt(null);
            subscription.setCurrentPeriodEnd(periodEnd);
            subscription.setRenewalDate(periodEnd);
        }
    }

    private void applyRemoteSnapshot(
            Subscription subscription,
            StripeGateway.RemoteSubscriptionSnapshot snapshot,
            SubscriptionPlan targetPlan
    ) {
        subscription.setPlan(targetPlan);
        subscription.setAmountMinorUnits(PlanLimitPolicy.getMonthlyPriceMinorUnits(targetPlan));
        if (StringUtils.hasText(snapshot.stripeCustomerId())) {
            subscription.setStripeCustomerId(snapshot.stripeCustomerId());
        }
        if (StringUtils.hasText(snapshot.stripeSubscriptionId())) {
            subscription.setStripeSubscriptionId(snapshot.stripeSubscriptionId());
        }
        if (StringUtils.hasText(snapshot.stripePriceId())) {
            subscription.setStripePriceId(snapshot.stripePriceId());
        }
        subscription.setStatus(mapStripeSubscriptionStatus(snapshot.status()));
        subscription.setCancelAtPeriodEnd(snapshot.cancelAtPeriodEnd());
        subscription.setTrialStartAt(snapshot.trialStartAt());
        subscription.setTrialEndAt(snapshot.trialEndAt());
        subscription.setCurrentPeriodStart(snapshot.currentPeriodStart());
        subscription.setCurrentPeriodEnd(snapshot.currentPeriodEnd());
        subscription.setRenewalDate(snapshot.cancelAtPeriodEnd() ? null : snapshot.currentPeriodEnd());
    }

    private BillingEventType resolvePlanChangeEvent(
            SubscriptionPlan previousPlan,
            SubscriptionPlan targetPlan,
            SubscriptionStatus status
    ) {
        if (status == SubscriptionStatus.TRIALING) {
            return BillingEventType.TRIAL_STARTED;
        }
        return PlanLimitPolicy.getTierRank(targetPlan) > PlanLimitPolicy.getTierRank(previousPlan)
                ? BillingEventType.PLAN_UPGRADED
                : BillingEventType.PLAN_DOWNGRADED;
    }

    private SubscriptionStatus mapStripeSubscriptionStatus(String stripeStatus) {
        if (!StringUtils.hasText(stripeStatus)) {
            return SubscriptionStatus.ACTIVE;
        }
        return switch (stripeStatus.trim().toLowerCase(Locale.ROOT)) {
            case "trialing" -> SubscriptionStatus.TRIALING;
            case "active" -> SubscriptionStatus.ACTIVE;
            case "past_due", "unpaid" -> SubscriptionStatus.PAST_DUE;
            case "canceled" -> SubscriptionStatus.CANCELED;
            case "incomplete", "incomplete_expired" -> SubscriptionStatus.INCOMPLETE;
            default -> throw new PaymentGatewayException("Unsupported Stripe subscription status: " + stripeStatus);
        };
    }

    private PaymentStatus mapStripePaymentStatus(String stripePaymentStatus) {
        if (!StringUtils.hasText(stripePaymentStatus)) {
            return PaymentStatus.PENDING;
        }
        return switch (stripePaymentStatus.trim().toLowerCase(Locale.ROOT)) {
            case "paid", "succeeded", "no_payment_required" -> PaymentStatus.SUCCEEDED;
            case "unpaid", "open", "pending" -> PaymentStatus.PENDING;
            case "canceled", "void" -> PaymentStatus.CANCELED;
            default -> PaymentStatus.FAILED;
        };
    }
}
