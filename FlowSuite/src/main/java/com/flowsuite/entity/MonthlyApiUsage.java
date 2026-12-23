package com.flowsuite.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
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
        name = "monthly_api_usage",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_monthly_usage_org_month",
                        columnNames = {"organization_id", "usage_year_month"}
                )
        },
        indexes = {
                @Index(name = "idx_monthly_usage_org_month", columnList = "organization_id, usage_year_month")
        }
)
public class MonthlyApiUsage extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "organization_id", nullable = false)
    private Long organizationId;

    @Column(name = "usage_year_month", nullable = false, length = 7)
    private String usageYearMonth;

    @Builder.Default
    @Column(name = "request_count", nullable = false)
    private long requestCount = 0L;

    @Column(name = "last_request_at")
    private Instant lastRequestAt;
}
