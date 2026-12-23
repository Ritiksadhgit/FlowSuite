package com.flowsuite.dto;

import com.flowsuite.enums.PaymentStatus;
import com.flowsuite.enums.SubscriptionPlan;

public record CheckoutSessionResponse(
        String sessionId,
        String checkoutUrl,
        String publishableKey,
        SubscriptionPlan plan,
        long amountMinorUnits,
        String currency,
        PaymentStatus paymentStatus,
        int trialDays
) {
}
