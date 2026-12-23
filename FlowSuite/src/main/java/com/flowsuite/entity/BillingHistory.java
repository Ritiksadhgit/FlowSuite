package com.flowsuite.entity;

import com.flowsuite.enums.BillingEventType;
import com.flowsuite.enums.PaymentStatus;
import com.flowsuite.enums.SubscriptionPlan;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ToString(exclude = {"organization", "subscription"})
@Entity
@Table(
        name = "billing_history",
        indexes = {
                @Index(name = "idx_billing_history_org_created", columnList = "organization_id, created_at"),
                @Index(name = "idx_billing_history_checkout_session", columnList = "stripe_checkout_session_id"),
                @Index(name = "idx_billing_history_invoice", columnList = "stripe_invoice_id")
        }
)
public class BillingHistory extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "organization_id", nullable = false)
    private Organization organization;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "subscription_id")
    private Subscription subscription;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 40)
    private BillingEventType eventType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private SubscriptionPlan plan;

    @Enumerated(EnumType.STRING)
    @Column(name = "previous_plan", length = 30)
    private SubscriptionPlan previousPlan;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_status", nullable = false, length = 30)
    private PaymentStatus paymentStatus;

    @Builder.Default
    @Column(name = "amount_minor_units", nullable = false)
    private long amountMinorUnits = 0L;

    @Builder.Default
    @Column(nullable = false, length = 10)
    private String currency = "INR";

    @Column(name = "stripe_checkout_session_id", length = 160)
    private String stripeCheckoutSessionId;

    @Column(name = "stripe_invoice_id", length = 160)
    private String stripeInvoiceId;

    @Column(name = "stripe_payment_intent_id", length = 160)
    private String stripePaymentIntentId;

    @Column(name = "hosted_invoice_url", length = 500)
    private String hostedInvoiceUrl;

    @Column(length = 500)
    private String description;

    @Column(name = "actor_user_id")
    private Long actorUserId;
}
