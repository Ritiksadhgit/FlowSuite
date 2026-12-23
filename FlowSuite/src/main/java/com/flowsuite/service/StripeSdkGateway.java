package com.flowsuite.service;

import com.flowsuite.config.StripeProperties;
import com.flowsuite.enums.SubscriptionPlan;
import com.flowsuite.exception.BadRequestException;
import com.flowsuite.exception.PaymentGatewayException;
import com.flowsuite.util.PlanLimitPolicy;
import com.stripe.exception.EventDataObjectDeserializationException;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.exception.StripeException;
import com.stripe.model.Event;
import com.stripe.model.EventDataObjectDeserializer;
import com.stripe.model.Invoice;
import com.stripe.model.StripeObject;
import com.stripe.model.Subscription;
import com.stripe.model.SubscriptionItem;
import com.stripe.model.checkout.Session;
import com.stripe.net.RequestOptions;
import com.stripe.net.Webhook;
import com.stripe.param.SubscriptionCancelParams;
import com.stripe.param.SubscriptionUpdateParams;
import com.stripe.param.checkout.SessionCreateParams;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.Locale;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class StripeSdkGateway implements StripeGateway {

    private static final String META_ORGANIZATION_ID = "organizationId";
    private static final String META_PLAN = "plan";

    private final StripeProperties stripeProperties;

    @Override
    public CheckoutSessionResult createCheckoutSession(CheckoutSessionCommand command) {
        RequestOptions options = buildRequestOptions();

        String successUrl = StringUtils.hasText(command.successUrl())
                ? command.successUrl()
                : stripeProperties.getSuccessUrl();
        String cancelUrl = StringUtils.hasText(command.cancelUrl())
                ? command.cancelUrl()
                : stripeProperties.getCancelUrl();

        SessionCreateParams.SubscriptionData.Builder subDataBuilder = SessionCreateParams.SubscriptionData.builder()
                .putMetadata(META_ORGANIZATION_ID, String.valueOf(command.organizationId()))
                .putMetadata(META_PLAN, command.plan().name());
        if (command.startTrial() && stripeProperties.getTrialDays() > 0) {
            subDataBuilder.setTrialPeriodDays((long) stripeProperties.getTrialDays());
        }

        SessionCreateParams.Builder builder = SessionCreateParams.builder()
                .setMode(SessionCreateParams.Mode.SUBSCRIPTION)
                .setSuccessUrl(successUrl)
                .setCancelUrl(cancelUrl)
                .setClientReferenceId(String.valueOf(command.organizationId()))
                .putMetadata(META_ORGANIZATION_ID, String.valueOf(command.organizationId()))
                .putMetadata(META_PLAN, command.plan().name())
                .setSubscriptionData(subDataBuilder.build())
                .addLineItem(buildLineItem(command.plan()));

        if (StringUtils.hasText(command.existingStripeCustomerId())) {
            builder.setCustomer(command.existingStripeCustomerId());
        } else if (StringUtils.hasText(command.customerEmail())) {
            builder.setCustomerEmail(command.customerEmail());
        }

        try {
            Session session = Session.create(builder.build(), options);
            return mapSession(session);
        } catch (StripeException ex) {
            throw new PaymentGatewayException("Stripe checkout session creation failed: " + ex.getMessage(), ex);
        }
    }

    @Override
    public CheckoutSessionResult retrieveCheckoutSession(String sessionId) {
        RequestOptions options = buildRequestOptions();
        try {
            Session session = Session.retrieve(sessionId, options);
            return mapSession(session);
        } catch (StripeException ex) {
            throw new PaymentGatewayException("Unable to verify checkout session with Stripe: " + ex.getMessage(), ex);
        }
    }

    @Override
    public RemoteSubscriptionSnapshot changeSubscriptionPlan(String stripeSubscriptionId, SubscriptionPlan targetPlan) {
        RequestOptions options = buildRequestOptions();
        try {
            Subscription subscription = Subscription.retrieve(stripeSubscriptionId, options);
            if (subscription.getItems() == null
                    || subscription.getItems().getData() == null
                    || subscription.getItems().getData().isEmpty()) {
                throw new PaymentGatewayException("Stripe subscription has no line items to update");
            }

            SubscriptionItem currentItem = subscription.getItems().getData().getFirst();
            SubscriptionUpdateParams.Item.Builder itemBuilder = SubscriptionUpdateParams.Item.builder()
                    .setId(currentItem.getId());

            String configuredPriceId = stripeProperties.getPriceIdForPlan(targetPlan);
            if (StringUtils.hasText(configuredPriceId)) {
                itemBuilder.setPrice(configuredPriceId);
            } else {
                String productId = currentItem.getPrice() != null ? currentItem.getPrice().getProduct() : null;
                if (!StringUtils.hasText(productId)) {
                    throw new PaymentGatewayException("Stripe price ID is required to change plan");
                }
                itemBuilder.setPriceData(
                        SubscriptionUpdateParams.Item.PriceData.builder()
                                .setCurrency(stripeProperties.getCurrency().toLowerCase(Locale.ROOT))
                                .setUnitAmount(PlanLimitPolicy.getMonthlyPriceMinorUnits(targetPlan))
                                .setProduct(productId)
                                .setRecurring(
                                        SubscriptionUpdateParams.Item.PriceData.Recurring.builder()
                                                .setInterval(SubscriptionUpdateParams.Item.PriceData.Recurring.Interval.MONTH)
                                                .build()
                                )
                                .build()
                );
            }

            SubscriptionUpdateParams params = SubscriptionUpdateParams.builder()
                    .setCancelAtPeriodEnd(false)
                    .putMetadata(META_PLAN, targetPlan.name())
                    .addItem(itemBuilder.build())
                    .build();

            Subscription updated = subscription.update(params, options);
            return mapSubscription(updated);
        } catch (StripeException ex) {
            throw new PaymentGatewayException("Failed to update Stripe subscription plan: " + ex.getMessage(), ex);
        }
    }

    @Override
    public RemoteSubscriptionSnapshot cancelSubscription(String stripeSubscriptionId, boolean immediate) {
        RequestOptions options = buildRequestOptions();
        try {
            Subscription subscription = Subscription.retrieve(stripeSubscriptionId, options);
            Subscription updated = immediate
                    ? subscription.cancel(SubscriptionCancelParams.builder().build(), options)
                    : subscription.update(
                            SubscriptionUpdateParams.builder().setCancelAtPeriodEnd(true).build(),
                            options
                    );
            return mapSubscription(updated);
        } catch (StripeException ex) {
            throw new PaymentGatewayException("Failed to cancel Stripe subscription: " + ex.getMessage(), ex);
        }
    }

    @Override
    public RemoteSubscriptionSnapshot reactivateSubscription(String stripeSubscriptionId) {
        RequestOptions options = buildRequestOptions();
        try {
            Subscription subscription = Subscription.retrieve(stripeSubscriptionId, options);
            Subscription updated = subscription.update(
                    SubscriptionUpdateParams.builder().setCancelAtPeriodEnd(false).build(),
                    options
            );
            return mapSubscription(updated);
        } catch (StripeException ex) {
            throw new PaymentGatewayException("Failed to reactivate Stripe subscription: " + ex.getMessage(), ex);
        }
    }

    @Override
    public ParsedStripeEvent parseAndVerifyWebhook(String payload, String signatureHeader) {
        if (!StringUtils.hasText(signatureHeader)) {
            throw new BadRequestException("Missing Stripe-Signature header");
        }
        String webhookSecret = stripeProperties.getWebhookSecret();
        if (!StringUtils.hasText(webhookSecret)) {
            throw new PaymentGatewayException("Stripe webhook secret is not configured");
        }

        Event event;
        try {
            event = Webhook.constructEvent(payload, signatureHeader, webhookSecret);
        } catch (SignatureVerificationException ex) {
            throw new BadRequestException("Invalid Stripe webhook signature");
        }

        StripeObject dataObject = deserializeEventObject(event.getDataObjectDeserializer());
        return mapEvent(event, dataObject);
    }

    private SessionCreateParams.LineItem buildLineItem(SubscriptionPlan plan) {
        String configuredPriceId = stripeProperties.getPriceIdForPlan(plan);
        if (StringUtils.hasText(configuredPriceId)) {
            return SessionCreateParams.LineItem.builder()
                    .setQuantity(1L)
                    .setPrice(configuredPriceId)
                    .build();
        }

        return SessionCreateParams.LineItem.builder()
                .setQuantity(1L)
                .setPriceData(
                        SessionCreateParams.LineItem.PriceData.builder()
                                .setCurrency(stripeProperties.getCurrency().toLowerCase(Locale.ROOT))
                                .setUnitAmount(PlanLimitPolicy.getMonthlyPriceMinorUnits(plan))
                                .setRecurring(
                                        SessionCreateParams.LineItem.PriceData.Recurring.builder()
                                                .setInterval(SessionCreateParams.LineItem.PriceData.Recurring.Interval.MONTH)
                                                .build()
                                )
                                .setProductData(
                                        SessionCreateParams.LineItem.PriceData.ProductData.builder()
                                                .setName("FlowSuite " + PlanLimitPolicy.getDisplayName(plan) + " Plan")
                                                .setDescription(PlanLimitPolicy.getDescription(plan))
                                                .build()
                                )
                                .build()
                )
                .build();
    }

    private RequestOptions buildRequestOptions() {
        String secretKey = stripeProperties.getSecretKey();
        if (!StringUtils.hasText(secretKey)) {
            throw new PaymentGatewayException("Stripe secret key (STRIPE_SECRET_KEY) is not configured");
        }
        return RequestOptions.builder().setApiKey(secretKey).build();
    }

    private StripeObject deserializeEventObject(EventDataObjectDeserializer deserializer) {
        if (deserializer == null) {
            return null;
        }
        return deserializer.getObject().orElseGet(() -> {
            try {
                return deserializer.deserializeUnsafe();
            } catch (EventDataObjectDeserializationException ex) {
                throw new BadRequestException("Unable to deserialize Stripe event payload");
            }
        });
    }

    private ParsedStripeEvent mapEvent(Event event, StripeObject dataObject) {
        String eventId = event.getId();
        String eventType = event.getType();

        if (dataObject instanceof Session session) {
            Long orgId = parseLong(getMetadataValue(session.getMetadata(), META_ORGANIZATION_ID));
            if (orgId == null) {
                orgId = parseLong(session.getClientReferenceId());
            }
            SubscriptionPlan plan = parsePlan(getMetadataValue(session.getMetadata(), META_PLAN));
            return new ParsedStripeEvent(
                    eventId,
                    eventType,
                    session.getId(),
                    session.getCustomer(),
                    session.getSubscription(),
                    null,
                    session.getPaymentIntent(),
                    null,
                    session.getPaymentStatus(),
                    null,
                    null,
                    session.getAmountTotal(),
                    normalizeCurrency(session.getCurrency()),
                    orgId,
                    plan,
                    null,
                    null,
                    null,
                    null
            );
        }

        if (dataObject instanceof Subscription subscription) {
            RemoteSubscriptionSnapshot snapshot = mapSubscription(subscription);
            Long orgId = parseLong(getMetadataValue(subscription.getMetadata(), META_ORGANIZATION_ID));
            SubscriptionPlan plan = parsePlan(getMetadataValue(subscription.getMetadata(), META_PLAN));
            return new ParsedStripeEvent(
                    eventId,
                    eventType,
                    subscription.getId(),
                    snapshot.stripeCustomerId(),
                    snapshot.stripeSubscriptionId(),
                    null,
                    null,
                    null,
                    null,
                    snapshot.status(),
                    snapshot.cancelAtPeriodEnd(),
                    null,
                    stripeProperties.getCurrency().toUpperCase(Locale.ROOT),
                    orgId,
                    plan,
                    snapshot.trialStartAt(),
                    snapshot.trialEndAt(),
                    snapshot.currentPeriodStart(),
                    snapshot.currentPeriodEnd()
            );
        }

        if (dataObject instanceof Invoice invoice) {
            String subscriptionId = null;
            if (invoice.getParent() != null && invoice.getParent().getSubscriptionDetails() != null) {
                subscriptionId = invoice.getParent().getSubscriptionDetails().getSubscription();
            }
            Long amount = invoice.getAmountPaid() != null && invoice.getAmountPaid() > 0
                    ? invoice.getAmountPaid()
                    : invoice.getAmountDue();
            return new ParsedStripeEvent(
                    eventId,
                    eventType,
                    invoice.getId(),
                    invoice.getCustomer(),
                    subscriptionId,
                    invoice.getId(),
                    null,
                    invoice.getHostedInvoiceUrl(),
                    invoice.getStatus(),
                    null,
                    null,
                    amount,
                    normalizeCurrency(invoice.getCurrency()),
                    parseLong(getMetadataValue(invoice.getMetadata(), META_ORGANIZATION_ID)),
                    parsePlan(getMetadataValue(invoice.getMetadata(), META_PLAN)),
                    null,
                    null,
                    toInstant(invoice.getPeriodStart()),
                    toInstant(invoice.getPeriodEnd())
            );
        }

        return new ParsedStripeEvent(
                eventId,
                eventType,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                stripeProperties.getCurrency().toUpperCase(Locale.ROOT),
                null,
                null,
                null,
                null,
                null,
                null
        );
    }

    private CheckoutSessionResult mapSession(Session session) {
        Long orgId = parseLong(getMetadataValue(session.getMetadata(), META_ORGANIZATION_ID));
        if (orgId == null) {
            orgId = parseLong(session.getClientReferenceId());
        }
        return new CheckoutSessionResult(
                session.getId(),
                session.getUrl(),
                session.getPaymentStatus(),
                session.getCustomer(),
                session.getSubscription(),
                orgId,
                parsePlan(getMetadataValue(session.getMetadata(), META_PLAN))
        );
    }

    private RemoteSubscriptionSnapshot mapSubscription(Subscription subscription) {
        String priceId = null;
        Instant periodStart = null;
        Instant periodEnd = null;
        if (subscription.getItems() != null
                && subscription.getItems().getData() != null
                && !subscription.getItems().getData().isEmpty()) {
            SubscriptionItem firstItem = subscription.getItems().getData().getFirst();
            if (firstItem.getPrice() != null) {
                priceId = firstItem.getPrice().getId();
            }
            periodStart = toInstant(firstItem.getCurrentPeriodStart());
            periodEnd = toInstant(firstItem.getCurrentPeriodEnd());
        }
        return new RemoteSubscriptionSnapshot(
                subscription.getId(),
                subscription.getCustomer(),
                priceId,
                subscription.getStatus(),
                Boolean.TRUE.equals(subscription.getCancelAtPeriodEnd()),
                toInstant(subscription.getTrialStart()),
                toInstant(subscription.getTrialEnd()),
                periodStart,
                periodEnd
        );
    }

    private String getMetadataValue(Map<String, String> metadata, String key) {
        return metadata != null ? metadata.get(key) : null;
    }

    private Long parseLong(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private SubscriptionPlan parsePlan(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        try {
            return SubscriptionPlan.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private Instant toInstant(Long epochSeconds) {
        return epochSeconds != null ? Instant.ofEpochSecond(epochSeconds) : null;
    }

    private String normalizeCurrency(String currency) {
        return StringUtils.hasText(currency)
                ? currency.trim().toUpperCase(Locale.ROOT)
                : stripeProperties.getCurrency().toUpperCase(Locale.ROOT);
    }
}
