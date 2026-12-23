package com.flowsuite.dto;

import com.flowsuite.entity.BillingHistory;
import com.flowsuite.enums.BillingEventType;
import com.flowsuite.enums.PaymentStatus;
import com.flowsuite.enums.SubscriptionPlan;

import java.time.Instant;

public record BillingHistoryResponse(
        Long id,
        Long organizationId,
        BillingEventType eventType,
        SubscriptionPlan plan,
        SubscriptionPlan previousPlan,
        PaymentStatus paymentStatus,
        long amountMinorUnits,
        String currency,
        String stripeCheckoutSessionId,
        String stripeInvoiceId,
        String hostedInvoiceUrl,
        String description,
        Instant createdAt
) {
    public static BillingHistoryResponse from(BillingHistory history) {
        return new BillingHistoryResponse(
                history.getId(),
                history.getOrganization().getId(),
                history.getEventType(),
                history.getPlan(),
                history.getPreviousPlan(),
                history.getPaymentStatus(),
                history.getAmountMinorUnits(),
                history.getCurrency(),
                history.getStripeCheckoutSessionId(),
                history.getStripeInvoiceId(),
                history.getHostedInvoiceUrl(),
                history.getDescription(),
                history.getCreatedAt()
        );
    }
}
