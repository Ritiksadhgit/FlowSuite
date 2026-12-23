package com.flowsuite.repository;

import com.flowsuite.entity.Subscription;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface SubscriptionRepository extends JpaRepository<Subscription, Long> {

    @Query("SELECT s FROM Subscription s JOIN FETCH s.organization WHERE s.organization.id = :organizationId")
    Optional<Subscription> findByOrganizationId(@Param("organizationId") Long organizationId);

    @Query("SELECT s FROM Subscription s JOIN FETCH s.organization WHERE s.stripeSubscriptionId = :stripeSubscriptionId")
    Optional<Subscription> findByStripeSubscriptionId(@Param("stripeSubscriptionId") String stripeSubscriptionId);

    @Query("SELECT s FROM Subscription s JOIN FETCH s.organization WHERE s.stripeCustomerId = :stripeCustomerId")
    Optional<Subscription> findByStripeCustomerId(@Param("stripeCustomerId") String stripeCustomerId);
}
