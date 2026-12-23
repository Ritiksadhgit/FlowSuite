package com.flowsuite.service;

import com.flowsuite.dto.CurrentUsageResponse;
import com.flowsuite.dto.LimitUtilizationItem;
import com.flowsuite.dto.MonthlyUsageResponse;
import com.flowsuite.dto.PagedResponse;
import com.flowsuite.dto.PlanUtilizationResponse;
import com.flowsuite.dto.UsageDashboardResponse;
import com.flowsuite.entity.MonthlyApiUsage;
import com.flowsuite.entity.Organization;
import com.flowsuite.entity.Subscription;
import com.flowsuite.enums.ProjectStatus;
import com.flowsuite.enums.SubscriptionPlan;
import com.flowsuite.enums.SubscriptionStatus;
import com.flowsuite.enums.TaskStatus;
import com.flowsuite.exception.ResourceNotFoundException;
import com.flowsuite.repository.MonthlyApiUsageRepository;
import com.flowsuite.repository.OrganizationRepository;
import com.flowsuite.repository.ProjectRepository;
import com.flowsuite.repository.SubscriptionRepository;
import com.flowsuite.repository.TaskRepository;
import com.flowsuite.repository.UserRepository;
import com.flowsuite.security.TenantContext;
import com.flowsuite.util.PlanLimitPolicy;
import com.flowsuite.util.SortValidationUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class UsageService {

    private static final Set<String> ALLOWED_HISTORY_SORT_FIELDS = Set.of(
            "id", "usageYearMonth", "requestCount", "lastRequestAt"
    );

    private final UserRepository userRepository;
    private final ProjectRepository projectRepository;
    private final TaskRepository taskRepository;
    private final OrganizationRepository organizationRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final MonthlyApiUsageRepository monthlyApiUsageRepository;
    private final UsageTrackingService usageTrackingService;

    @Transactional(readOnly = true)
    public UsageDashboardResponse getDashboard() {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        String currentMonth = usageTrackingService.currentYearMonth();
        usageTrackingService.flushOrganizationUsage(organizationId);

        SubscriptionSnapshot sub = resolveSubscriptionSnapshot(organizationId);
        MemberCounts members = fetchMemberCounts(organizationId);
        ProjectCounts projects = fetchProjectCounts(organizationId);
        TaskCounts tasks = fetchTaskCounts(organizationId);

        long apiUsed = monthlyApiUsageRepository
                .findByOrganizationIdAndUsageYearMonth(organizationId, currentMonth)
                .map(MonthlyApiUsage::getRequestCount)
                .orElse(0L);

        LimitUtilizationItem seatsItem = buildSeatsUtilization(members.active(), sub.plan());
        LimitUtilizationItem projectsItem = buildProjectsUtilization(projects.total(), sub.plan());
        LimitUtilizationItem apiItem = buildApiUtilization(apiUsed, sub.plan());

        return new UsageDashboardResponse(
                organizationId,
                sub.plan(),
                sub.status(),
                sub.renewalDate(),
                sub.trialEndAt(),
                members.total(),
                members.active(),
                members.inactive(),
                projects.total(),
                projects.active(),
                projects.completed(),
                tasks.total(),
                tasks.pending(),
                tasks.inProgress(),
                tasks.completed(),
                currentMonth,
                apiUsed,
                seatsItem,
                projectsItem,
                apiItem
        );
    }

    @Transactional(readOnly = true)
    public CurrentUsageResponse getCurrentUsage() {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        String currentMonth = usageTrackingService.currentYearMonth();
        usageTrackingService.flushOrganizationUsage(organizationId);

        SubscriptionSnapshot sub = resolveSubscriptionSnapshot(organizationId);
        long activeSeats = userRepository.countByOrganizationIdAndActiveTrue(organizationId);
        long totalProjects = projectRepository.countByOrganizationId(organizationId);

        MonthlyApiUsage currentUsageRow = monthlyApiUsageRepository
                .findByOrganizationIdAndUsageYearMonth(organizationId, currentMonth)
                .orElse(null);

        long apiUsed = currentUsageRow != null ? currentUsageRow.getRequestCount() : 0L;
        Instant lastRequestAt = currentUsageRow != null ? currentUsageRow.getLastRequestAt() : null;
        LimitUtilizationItem apiItem = buildApiUtilization(apiUsed, sub.plan());

        int maxSeats = PlanLimitPolicy.getMaxSeats(sub.plan());
        int maxProjects = PlanLimitPolicy.getMaxProjects(sub.plan());

        return new CurrentUsageResponse(
                organizationId,
                currentMonth,
                sub.plan(),
                sub.status(),
                apiUsed,
                apiItem.limit(),
                apiItem.remaining() != null ? apiItem.remaining() : 0L,
                apiItem.utilizationPercent(),
                activeSeats,
                maxSeats == Integer.MAX_VALUE ? -1L : maxSeats,
                totalProjects,
                maxProjects == Integer.MAX_VALUE ? -1L : maxProjects,
                lastRequestAt
        );
    }

    @Transactional(readOnly = true)
    public PagedResponse<MonthlyUsageResponse> getMonthlyUsageHistory(Pageable pageable) {
        SortValidationUtil.validateSort(pageable, ALLOWED_HISTORY_SORT_FIELDS);
        Long organizationId = TenantContext.getCurrentOrganizationId();
        usageTrackingService.flushOrganizationUsage(organizationId);

        SubscriptionSnapshot sub = resolveSubscriptionSnapshot(organizationId);
        long monthlyLimit = PlanLimitPolicy.getMonthlyApiRequestLimit(sub.plan());

        Page<MonthlyApiUsage> page = monthlyApiUsageRepository
                .findAllByOrganizationIdOrderByUsageYearMonthDesc(organizationId, pageable);

        Page<MonthlyUsageResponse> mapped = page.map(row -> {
            LimitUtilizationItem item = LimitUtilizationItem.of(row.getRequestCount(), monthlyLimit, false);
            return new MonthlyUsageResponse(
                    organizationId,
                    row.getUsageYearMonth(),
                    row.getRequestCount(),
                    monthlyLimit,
                    item.utilizationPercent(),
                    row.getLastRequestAt()
            );
        });
        return PagedResponse.from(mapped);
    }

    @Transactional(readOnly = true)
    public PlanUtilizationResponse getPlanUtilization() {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        String currentMonth = usageTrackingService.currentYearMonth();
        usageTrackingService.flushOrganizationUsage(organizationId);

        SubscriptionSnapshot sub = resolveSubscriptionSnapshot(organizationId);
        long activeSeats = userRepository.countByOrganizationIdAndActiveTrue(organizationId);
        long totalProjects = projectRepository.countByOrganizationId(organizationId);
        long apiUsed = monthlyApiUsageRepository
                .findByOrganizationIdAndUsageYearMonth(organizationId, currentMonth)
                .map(MonthlyApiUsage::getRequestCount)
                .orElse(0L);

        return new PlanUtilizationResponse(
                organizationId,
                sub.plan(),
                sub.status(),
                buildSeatsUtilization(activeSeats, sub.plan()),
                buildProjectsUtilization(totalProjects, sub.plan()),
                buildApiUtilization(apiUsed, sub.plan())
        );
    }

    private SubscriptionSnapshot resolveSubscriptionSnapshot(Long organizationId) {
        Subscription sub = subscriptionRepository.findByOrganizationId(organizationId).orElse(null);
        if (sub != null) {
            return new SubscriptionSnapshot(
                    sub.getPlan(),
                    sub.getStatus(),
                    sub.getRenewalDate(),
                    sub.getTrialEndAt()
            );
        }
        Organization org = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));
        return new SubscriptionSnapshot(org.getPlan(), SubscriptionStatus.ACTIVE, null, null);
    }

    private MemberCounts fetchMemberCounts(Long organizationId) {
        long total = userRepository.countByOrganizationId(organizationId);
        long active = userRepository.countByOrganizationIdAndActiveTrue(organizationId);
        long inactive = Math.max(0L, total - active);
        return new MemberCounts(total, active, inactive);
    }

    private ProjectCounts fetchProjectCounts(Long organizationId) {
        Map<ProjectStatus, Long> counts = new EnumMap<>(ProjectStatus.class);
        List<Object[]> rows = projectRepository.countByOrganizationIdGroupByStatus(organizationId);
        long total = 0L;
        for (Object[] row : rows) {
            ProjectStatus status = (ProjectStatus) row[0];
            long count = (Long) row[1];
            counts.put(status, count);
            total += count;
        }
        return new ProjectCounts(
                total,
                counts.getOrDefault(ProjectStatus.ACTIVE, 0L),
                counts.getOrDefault(ProjectStatus.COMPLETED, 0L)
        );
    }

    private TaskCounts fetchTaskCounts(Long organizationId) {
        Map<TaskStatus, Long> counts = new EnumMap<>(TaskStatus.class);
        List<Object[]> rows = taskRepository.countByOrganizationIdGroupByStatus(organizationId);
        long total = 0L;
        for (Object[] row : rows) {
            TaskStatus status = (TaskStatus) row[0];
            long count = (Long) row[1];
            counts.put(status, count);
            total += count;
        }
        long pending = counts.getOrDefault(TaskStatus.TODO, 0L);
        long inProgress = counts.getOrDefault(TaskStatus.IN_PROGRESS, 0L)
                + counts.getOrDefault(TaskStatus.IN_REVIEW, 0L);
        long completed = counts.getOrDefault(TaskStatus.DONE, 0L);
        return new TaskCounts(total, pending, inProgress, completed);
    }

    private LimitUtilizationItem buildSeatsUtilization(long activeSeats, SubscriptionPlan plan) {
        int maxSeats = PlanLimitPolicy.getMaxSeats(plan);
        return LimitUtilizationItem.of(activeSeats, maxSeats, maxSeats == Integer.MAX_VALUE);
    }

    private LimitUtilizationItem buildProjectsUtilization(long totalProjects, SubscriptionPlan plan) {
        int maxProjects = PlanLimitPolicy.getMaxProjects(plan);
        return LimitUtilizationItem.of(totalProjects, maxProjects, maxProjects == Integer.MAX_VALUE);
    }

    private LimitUtilizationItem buildApiUtilization(long apiUsed, SubscriptionPlan plan) {
        long limit = PlanLimitPolicy.getMonthlyApiRequestLimit(plan);
        return LimitUtilizationItem.of(apiUsed, limit, false);
    }

    private record SubscriptionSnapshot(
            SubscriptionPlan plan,
            SubscriptionStatus status,
            Instant renewalDate,
            Instant trialEndAt
    ) {
    }

    private record MemberCounts(long total, long active, long inactive) {
    }

    private record ProjectCounts(long total, long active, long completed) {
    }

    private record TaskCounts(long total, long pending, long inProgress, long completed) {
    }
}
