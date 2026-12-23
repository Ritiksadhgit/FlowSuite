package com.flowsuite.controller;

import com.flowsuite.dto.CurrentUsageResponse;
import com.flowsuite.dto.MonthlyUsageResponse;
import com.flowsuite.dto.PagedResponse;
import com.flowsuite.dto.PlanUtilizationResponse;
import com.flowsuite.dto.UsageDashboardResponse;
import com.flowsuite.service.UsageService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/usage")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'MANAGER')")
public class UsageController {

    private final UsageService usageService;

    @GetMapping("/dashboard")
    public ResponseEntity<UsageDashboardResponse> getDashboard() {
        return ResponseEntity.ok(usageService.getDashboard());
    }

    @GetMapping("/current")
    public ResponseEntity<CurrentUsageResponse> getCurrentUsage() {
        return ResponseEntity.ok(usageService.getCurrentUsage());
    }

    @GetMapping("/history")
    public ResponseEntity<PagedResponse<MonthlyUsageResponse>> getUsageHistory(
            @PageableDefault(size = 12) Pageable pageable
    ) {
        return ResponseEntity.ok(usageService.getMonthlyUsageHistory(pageable));
    }

    @GetMapping("/limits")
    public ResponseEntity<PlanUtilizationResponse> getPlanUtilization() {
        return ResponseEntity.ok(usageService.getPlanUtilization());
    }
}
