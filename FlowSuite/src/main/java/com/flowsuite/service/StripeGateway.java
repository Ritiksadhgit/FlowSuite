package com.flowsuite.service;

import com.flowsuite.enums.SubscriptionPlan;

import java.time.Instant;

public interface StripeGateway {

    CheckoutSessionResult createCheckoutSession(CheckoutSessionCommand command);

    CheckoutSessionResult retrieveCheckoutSession(String sessionId);

    RemoteSubscriptionSnapshot changeSubscriptionPlan(String stripeSubscriptionId, SubscriptionPlan targetPlan);

    RemoteSubscriptionSnapshot cancelSubscription(String stripeSubscriptionId, boolean immediate);

    RemoteSubscriptionSnapshot reactivateSubscription(String stripeSubscriptionId);

    ParsedStripeEvent parseAndVerifyWebhook(String payload, String signatureHeader);

    record CheckoutSessionCommand(
            Long organizationId,
            String organizationName,
            String customerEmail,
            String existingStripeCustomerId,
            SubscriptionPlan plan,
            boolean startTrial,
            String successUrl,
            String cancelUrl
    ) {
    }

    record CheckoutSessionResult(
            String sessionId,
            String checkoutUrl,
            String paymentStatus,
            String customerId,
            String subscriptionId,
            Long organizationId,
            SubscriptionPlan plan
    ) {
    }

    record RemoteSubscriptionSnapshot(
            String stripeSubscriptionId,
            String stripeCustomerId,
            String stripePriceId,
            String status,
            boolean cancelAtPeriodEnd,
            Instant trialStartAt,
            Instant trialEndAt,
            Instant currentPeriodStart,
            Instant currentPeriodEnd
    ) {
    }

    record ParsedStripeEvent(
            String eventId,
            String eventType,
            String stripeObjectId,
            String stripeCustomerId,
            String stripeSubscriptionId,
            String stripeInvoiceId,
            String stripePaymentIntentId,
            String hostedInvoiceUrl,
            String paymentStatus,
            String subscriptionStatus,
            Boolean cancelAtPeriodEnd,
            Long amountMinorUnits,
            String currency,
            Long organizationId,
            SubscriptionPlan plan,
            Instant trialStartAt,
            Instant trialEndAt,
            Instant currentPeriodStart,
            Instant currentPeriodEnd
    ) {
    }
}
