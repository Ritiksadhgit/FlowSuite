package com.flowsuite.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(
        name = "stripe_webhook_events",
        indexes = {
                @Index(name = "idx_stripe_webhook_org", columnList = "organization_id")
        }
)
public class StripeWebhookEvent extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "stripe_event_id", nullable = false, unique = true, length = 120)
    private String stripeEventId;

    @Column(name = "event_type", nullable = false, length = 120)
    private String eventType;

    @Column(name = "organization_id")
    private Long organizationId;

    @Builder.Default
    @Column(nullable = false)
    private boolean processed = true;

    @Column(name = "processed_at", nullable = false)
    private Instant processedAt;

    @Column(length = 500)
    private String summary;
}
