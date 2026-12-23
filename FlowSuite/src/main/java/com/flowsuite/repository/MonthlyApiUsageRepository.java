package com.flowsuite.repository;

import com.flowsuite.entity.MonthlyApiUsage;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface MonthlyApiUsageRepository extends JpaRepository<MonthlyApiUsage, Long> {

    Optional<MonthlyApiUsage> findByOrganizationIdAndUsageYearMonth(Long organizationId, String usageYearMonth);

    Page<MonthlyApiUsage> findAllByOrganizationIdOrderByUsageYearMonthDesc(Long organizationId, Pageable pageable);

    @Modifying
    @Query("""
            UPDATE MonthlyApiUsage m
            SET m.requestCount = m.requestCount + :delta,
                m.lastRequestAt = :lastRequestAt,
                m.updatedAt = :lastRequestAt
            WHERE m.organizationId = :organizationId
              AND m.usageYearMonth = :usageYearMonth
            """)
    int incrementUsageCount(
            @Param("organizationId") Long organizationId,
            @Param("usageYearMonth") String usageYearMonth,
            @Param("delta") long delta,
            @Param("lastRequestAt") Instant lastRequestAt
    );
}
