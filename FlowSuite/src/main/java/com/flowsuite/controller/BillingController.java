package com.flowsuite.controller;

import com.flowsuite.dto.BillingHistoryResponse;
import com.flowsuite.dto.CancelSubscriptionRequest;
import com.flowsuite.dto.ChangePlanRequest;
import com.flowsuite.dto.CheckoutSessionResponse;
import com.flowsuite.dto.CreateCheckoutSessionRequest;
import com.flowsuite.dto.PagedResponse;
import com.flowsuite.dto.PaymentStatusResponse;
import com.flowsuite.dto.PlanResponse;
import com.flowsuite.dto.SubscriptionResponse;
import com.flowsuite.dto.WebhookAckResponse;
import com.flowsuite.service.SubscriptionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/billing")
@RequiredArgsConstructor
public class BillingController {

    private final SubscriptionService subscriptionService;

    @GetMapping("/plans")
    public ResponseEntity<List<PlanResponse>> getAvailablePlans() {
        return ResponseEntity.ok(subscriptionService.getAvailablePlans());
    }

    @GetMapping("/subscription")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<SubscriptionResponse> getCurrentSubscription() {
        return ResponseEntity.ok(subscriptionService.getCurrentSubscription());
    }

    @PostMapping("/checkout-session")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<CheckoutSessionResponse> createCheckoutSession(
            @Valid @RequestBody CreateCheckoutSessionRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(subscriptionService.createCheckoutSession(request));
    }

    @PostMapping("/subscription/change-plan")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<SubscriptionResponse> changePlan(@Valid @RequestBody ChangePlanRequest request) {
        return ResponseEntity.ok(subscriptionService.changePlan(request));
    }

    @PostMapping("/subscription/cancel")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<SubscriptionResponse> cancelSubscription(
            @RequestBody(required = false) CancelSubscriptionRequest request
    ) {
        return ResponseEntity.ok(subscriptionService.cancelSubscription(request));
    }

    @PostMapping("/subscription/reactivate")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<SubscriptionResponse> reactivateSubscription() {
        return ResponseEntity.ok(subscriptionService.reactivateSubscription());
    }

    @GetMapping("/history")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<PagedResponse<BillingHistoryResponse>> getBillingHistory(
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(subscriptionService.getBillingHistory(pageable));
    }

    @GetMapping("/payment-status")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<PaymentStatusResponse> getPaymentStatus(
            @RequestParam(required = false) String sessionId
    ) {
        return ResponseEntity.ok(subscriptionService.getPaymentStatus(sessionId));
    }

    @PostMapping("/webhook")
    public ResponseEntity<WebhookAckResponse> handleStripeWebhook(
            @RequestBody String payload,
            @RequestHeader(value = "Stripe-Signature", required = false) String signatureHeader
    ) {
        return ResponseEntity.ok(subscriptionService.handleStripeWebhook(payload, signatureHeader));
    }
}
