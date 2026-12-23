package com.flowsuite.service;

import com.flowsuite.dto.CurrentUsageResponse;
import com.flowsuite.dto.MonthlyUsageResponse;
import com.flowsuite.dto.PagedResponse;
import com.flowsuite.dto.PlanUtilizationResponse;
import com.flowsuite.dto.UsageDashboardResponse;
import com.flowsuite.entity.MonthlyApiUsage;
import com.flowsuite.entity.Organization;
import com.flowsuite.entity.Subscription;
import com.flowsuite.entity.User;
import com.flowsuite.enums.ProjectStatus;
import com.flowsuite.enums.Role;
import com.flowsuite.enums.SubscriptionPlan;
import com.flowsuite.enums.SubscriptionStatus;
import com.flowsuite.enums.TaskStatus;
import com.flowsuite.repository.MonthlyApiUsageRepository;
import com.flowsuite.repository.OrganizationRepository;
import com.flowsuite.repository.ProjectRepository;
import com.flowsuite.repository.SubscriptionRepository;
import com.flowsuite.repository.TaskRepository;
import com.flowsuite.repository.UserRepository;
import com.flowsuite.security.UserPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UsageServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private TaskRepository taskRepository;
    @Mock
    private OrganizationRepository organizationRepository;
    @Mock
    private SubscriptionRepository subscriptionRepository;
    @Mock
    private MonthlyApiUsageRepository monthlyApiUsageRepository;
    @Mock
    private UsageTrackingService usageTrackingService;

    @InjectMocks
    private UsageService usageService;

    private Organization org;

    @BeforeEach
    void setUp() {
        org = Organization.builder()
                .id(1L)
                .name("Acme Corp")
                .slug("acme-corp")
                .plan(SubscriptionPlan.FREE)
                .active(true)
                .build();
        User owner = User.builder()
                .id(10L)
                .organization(org)
                .fullName("Owner User")
                .email("owner@acme.com")
                .passwordHash("hash")
                .role(Role.OWNER)
                .active(true)
                .build();
        UserPrincipal principal = UserPrincipal.from(owner);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void getDashboardComputesTenantStatisticsAndUtilizationPercentages() {
        Instant renewal = Instant.now().plus(20, ChronoUnit.DAYS);
        Subscription sub = Subscription.builder()
                .id(5L)
                .organization(org)
                .plan(SubscriptionPlan.FREE)
                .status(SubscriptionStatus.ACTIVE)
                .renewalDate(renewal)
                .build();

        when(usageTrackingService.currentYearMonth()).thenReturn("2026-12");
        when(subscriptionRepository.findByOrganizationId(1L)).thenReturn(Optional.of(sub));
        when(userRepository.countByOrganizationId(1L)).thenReturn(3L);
        when(userRepository.countByOrganizationIdAndActiveTrue(1L)).thenReturn(2L);

        when(projectRepository.countByOrganizationIdGroupByStatus(1L)).thenReturn(List.of(
                new Object[]{ProjectStatus.ACTIVE, 1L},
                new Object[]{ProjectStatus.COMPLETED, 0L}
        ));
        when(taskRepository.countByOrganizationIdGroupByStatus(1L)).thenReturn(List.of(
                new Object[]{TaskStatus.TODO, 4L},
                new Object[]{TaskStatus.IN_PROGRESS, 2L},
                new Object[]{TaskStatus.IN_REVIEW, 1L},
                new Object[]{TaskStatus.DONE, 5L}
        ));
        when(monthlyApiUsageRepository.findByOrganizationIdAndUsageYearMonth(1L, "2026-12"))
                .thenReturn(Optional.of(MonthlyApiUsage.builder()
                        .organizationId(1L)
                        .usageYearMonth("2026-12")
                        .requestCount(250L)
                        .lastRequestAt(Instant.now())
                        .build()));

        UsageDashboardResponse dashboard = usageService.getDashboard();

        verify(usageTrackingService).flushOrganizationUsage(1L);
        assertThat(dashboard.organizationId()).isEqualTo(1L);
        assertThat(dashboard.plan()).isEqualTo(SubscriptionPlan.FREE);
        assertThat(dashboard.subscriptionStatus()).isEqualTo(SubscriptionStatus.ACTIVE);
        assertThat(dashboard.totalMembers()).isEqualTo(3L);
        assertThat(dashboard.activeMembers()).isEqualTo(2L);
        assertThat(dashboard.inactiveMembers()).isEqualTo(1L);
        assertThat(dashboard.totalProjects()).isEqualTo(1L);
        assertThat(dashboard.activeProjects()).isEqualTo(1L);
        assertThat(dashboard.completedProjects()).isEqualTo(0L);
        assertThat(dashboard.totalTasks()).isEqualTo(12L);
        assertThat(dashboard.pendingTasks()).isEqualTo(4L);
        assertThat(dashboard.inProgressTasks()).isEqualTo(3L);
        assertThat(dashboard.completedTasks()).isEqualTo(5L);
        assertThat(dashboard.monthlyApiRequestsUsed()).isEqualTo(250L);

        assertThat(dashboard.seats().used()).isEqualTo(2L);
        assertThat(dashboard.seats().limit()).isEqualTo(3L);
        assertThat(dashboard.seats().remaining()).isEqualTo(1L);
        assertThat(dashboard.seats().utilizationPercent()).isEqualTo(66.67);

        assertThat(dashboard.projects().used()).isEqualTo(1L);
        assertThat(dashboard.projects().limit()).isEqualTo(2L);
        assertThat(dashboard.projects().remaining()).isEqualTo(1L);
        assertThat(dashboard.projects().utilizationPercent()).isEqualTo(50.0);

        assertThat(dashboard.apiRequests().used()).isEqualTo(250L);
        assertThat(dashboard.apiRequests().limit()).isEqualTo(1_000L);
        assertThat(dashboard.apiRequests().remaining()).isEqualTo(750L);
        assertThat(dashboard.apiRequests().utilizationPercent()).isEqualTo(25.0);
    }

    @Test
    void getPlanUtilizationMarksEnterpriseSeatsAndProjectsAsUnlimited() {
        org.setPlan(SubscriptionPlan.ENTERPRISE);
        Subscription sub = Subscription.builder()
                .id(6L)
                .organization(org)
                .plan(SubscriptionPlan.ENTERPRISE)
                .status(SubscriptionStatus.ACTIVE)
                .build();

        when(usageTrackingService.currentYearMonth()).thenReturn("2026-12");
        when(subscriptionRepository.findByOrganizationId(1L)).thenReturn(Optional.of(sub));
        when(userRepository.countByOrganizationIdAndActiveTrue(1L)).thenReturn(120L);
        when(projectRepository.countByOrganizationId(1L)).thenReturn(85L);
        when(monthlyApiUsageRepository.findByOrganizationIdAndUsageYearMonth(1L, "2026-12"))
                .thenReturn(Optional.of(MonthlyApiUsage.builder()
                        .organizationId(1L)
                        .usageYearMonth("2026-12")
                        .requestCount(500_000L)
                        .build()));

        PlanUtilizationResponse limits = usageService.getPlanUtilization();

        assertThat(limits.seats().unlimited()).isTrue();
        assertThat(limits.seats().limit()).isEqualTo(-1L);
        assertThat(limits.seats().remaining()).isNull();
        assertThat(limits.projects().unlimited()).isTrue();
        assertThat(limits.projects().limit()).isEqualTo(-1L);
        assertThat(limits.apiRequests().unlimited()).isFalse();
        assertThat(limits.apiRequests().limit()).isEqualTo(1_000_000L);
        assertThat(limits.apiRequests().utilizationPercent()).isEqualTo(50.0);
    }

    @Test
    void getCurrentUsageAndHistoryFallBackToOrganizationPlanWhenNoSubscriptionRowExists() {
        org.setPlan(SubscriptionPlan.STARTER);
        Instant lastRequest = Instant.now();

        when(usageTrackingService.currentYearMonth()).thenReturn("2026-12");
        when(subscriptionRepository.findByOrganizationId(1L)).thenReturn(Optional.empty());
        when(organizationRepository.findById(1L)).thenReturn(Optional.of(org));
        when(userRepository.countByOrganizationIdAndActiveTrue(1L)).thenReturn(4L);
        when(projectRepository.countByOrganizationId(1L)).thenReturn(5L);

        MonthlyApiUsage dec = MonthlyApiUsage.builder()
                .organizationId(1L)
                .usageYearMonth("2026-12")
                .requestCount(2_500L)
                .lastRequestAt(lastRequest)
                .build();
        when(monthlyApiUsageRepository.findByOrganizationIdAndUsageYearMonth(1L, "2026-12"))
                .thenReturn(Optional.of(dec));

        PageRequest pageable = PageRequest.of(0, 12);
        Page<MonthlyApiUsage> historyPage = new PageImpl<>(List.of(dec), pageable, 1);
        when(monthlyApiUsageRepository.findAllByOrganizationIdOrderByUsageYearMonthDesc(1L, pageable))
                .thenReturn(historyPage);

        CurrentUsageResponse current = usageService.getCurrentUsage();
        assertThat(current.plan()).isEqualTo(SubscriptionPlan.STARTER);
        assertThat(current.apiRequestsLimit()).isEqualTo(10_000L);
        assertThat(current.remainingApiRequests()).isEqualTo(7_500L);
        assertThat(current.maxSeats()).isEqualTo(10L);
        assertThat(current.maxProjects()).isEqualTo(20L);

        PagedResponse<MonthlyUsageResponse> history = usageService.getMonthlyUsageHistory(pageable);
        assertThat(history.content()).hasSize(1);
        assertThat(history.content().getFirst().usageYearMonth()).isEqualTo("2026-12");
        assertThat(history.content().getFirst().utilizationPercent()).isEqualTo(25.0);
    }
}
