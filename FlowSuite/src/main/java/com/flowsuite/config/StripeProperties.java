package com.flowsuite.config;

import com.flowsuite.enums.SubscriptionPlan;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "app.stripe")
public class StripeProperties {

    private String secretKey = "";
    private String publishableKey = "";
    private String webhookSecret = "";
    private String currency = "inr";
    private int trialDays = 14;
    private String successUrl = "http://localhost:5173/billing/success?session_id={CHECKOUT_SESSION_ID}";
    private String cancelUrl = "http://localhost:5173/billing/cancel";
    private String starterPriceId = "";
    private String professionalPriceId = "";
    private String enterprisePriceId = "";

    public String getPriceIdForPlan(SubscriptionPlan plan) {
        return switch (plan) {
            case FREE -> "";
            case STARTER -> starterPriceId;
            case PROFESSIONAL -> professionalPriceId;
            case ENTERPRISE -> enterprisePriceId;
        };
    }
}
