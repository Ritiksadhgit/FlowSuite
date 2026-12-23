package com.flowsuite.repository;

import com.flowsuite.entity.BillingHistory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface BillingHistoryRepository extends JpaRepository<BillingHistory, Long> {

    @EntityGraph(attributePaths = {"organization", "subscription"})
    Page<BillingHistory> findAllByOrganizationId(Long organizationId, Pageable pageable);

    Optional<BillingHistory> findFirstByOrganizationIdAndStripeCheckoutSessionIdOrderByCreatedAtDesc(
            Long organizationId,
            String stripeCheckoutSessionId
    );

    Optional<BillingHistory> findFirstByOrganizationIdOrderByCreatedAtDesc(Long organizationId);
}
