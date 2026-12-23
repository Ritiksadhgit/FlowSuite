package com.flowsuite.service;

import com.flowsuite.config.StripeProperties;
import com.flowsuite.enums.SubscriptionPlan;
import com.flowsuite.exception.BadRequestException;
import com.flowsuite.exception.PaymentGatewayException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StripeSdkGatewayTest {

    private static final String WEBHOOK_SECRET = "whsec_test_flowsuite_signing_secret_123456";

    private StripeSdkGateway gateway;
    private StripeProperties properties;

    @BeforeEach
    void setUp() {
        properties = new StripeProperties();
        properties.setSecretKey("");
        properties.setWebhookSecret(WEBHOOK_SECRET);
        properties.setCurrency("inr");
        gateway = new StripeSdkGateway(properties);
    }

    @Test
    void parseAndVerifyWebhookValidatesRealStripeHmacSignatureAndExtractsMetadata() throws Exception {
        String payload = """
                {
                  "id": "evt_test_123",
                  "object": "event",
                  "api_version": "2025-03-31.basil",
                  "type": "checkout.session.completed",
                  "data": {
                    "object": {
                      "id": "cs_test_abc",
                      "object": "checkout.session",
                      "client_reference_id": "42",
                      "customer": "cus_test_42",
                      "subscription": "sub_test_42",
                      "payment_status": "paid",
                      "amount_total": 99900,
                      "currency": "inr",
                      "metadata": {
                        "organizationId": "42",
                        "plan": "PROFESSIONAL"
                      }
                    }
                  }
                }
                """;
        String signatureHeader = signPayload(payload, WEBHOOK_SECRET);

        StripeGateway.ParsedStripeEvent parsed = gateway.parseAndVerifyWebhook(payload, signatureHeader);

        assertThat(parsed.eventId()).isEqualTo("evt_test_123");
        assertThat(parsed.eventType()).isEqualTo("checkout.session.completed");
        assertThat(parsed.stripeObjectId()).isEqualTo("cs_test_abc");
        assertThat(parsed.stripeCustomerId()).isEqualTo("cus_test_42");
        assertThat(parsed.stripeSubscriptionId()).isEqualTo("sub_test_42");
        assertThat(parsed.paymentStatus()).isEqualTo("paid");
        assertThat(parsed.organizationId()).isEqualTo(42L);
        assertThat(parsed.plan()).isEqualTo(SubscriptionPlan.PROFESSIONAL);
        assertThat(parsed.amountMinorUnits()).isEqualTo(99900L);
        assertThat(parsed.currency()).isEqualTo("INR");
    }

    @Test
    void parseAndVerifyWebhookRejectsInvalidOrMissingSignature() {
        String payload = "{\"id\":\"evt_1\",\"object\":\"event\",\"type\":\"checkout.session.completed\"}";

        assertThatThrownBy(() -> gateway.parseAndVerifyWebhook(payload, null))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Missing Stripe-Signature");

        assertThatThrownBy(() -> gateway.parseAndVerifyWebhook(payload, "t=123,v1=deadbeef"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Invalid Stripe webhook signature");
    }

    @Test
    void createCheckoutSessionRequiresConfiguredStripeSecretKey() {
        StripeGateway.CheckoutSessionCommand command = new StripeGateway.CheckoutSessionCommand(
                1L, "Acme", "owner@acme.com", null, SubscriptionPlan.STARTER, true, null, null
        );

        assertThatThrownBy(() -> gateway.createCheckoutSession(command))
                .isInstanceOf(PaymentGatewayException.class)
                .hasMessageContaining("STRIPE_SECRET_KEY");
    }

    private String signPayload(String payload, String secret) throws Exception {
        long timestamp = Instant.now().getEpochSecond();
        String signedPayload = timestamp + "." + payload;
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String signature = HexFormat.of().formatHex(mac.doFinal(signedPayload.getBytes(StandardCharsets.UTF_8)));
        return "t=" + timestamp + ",v1=" + signature;
    }
}
