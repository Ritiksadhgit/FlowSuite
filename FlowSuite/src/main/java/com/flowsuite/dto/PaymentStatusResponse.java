package com.flowsuite.dto;

import com.flowsuite.enums.PaymentStatus;
import com.flowsuite.enums.SubscriptionPlan;
import com.flowsuite.enums.SubscriptionStatus;

import java.time.Instant;

public record PaymentStatusResponse(
        Long organizationId,
        SubscriptionPlan plan,
        SubscriptionStatus subscriptionStatus,
        PaymentStatus paymentStatus,
        String stripeCheckoutSessionId,
        long amountMinorUnits,
        String currency,
        boolean verifiedWithStripe,
        String message,
        Instant checkedAt
) {
}
