package com.flowsuite.service;

import com.flowsuite.dto.CreateProjectRequest;
import com.flowsuite.dto.PagedResponse;
import com.flowsuite.dto.ProjectResponse;
import com.flowsuite.dto.UpdateProjectRequest;
import com.flowsuite.dto.UpdateProjectStatusRequest;
import com.flowsuite.entity.Organization;
import com.flowsuite.entity.Project;
import com.flowsuite.entity.User;
import com.flowsuite.enums.AuditAction;
import com.flowsuite.enums.AuditEntityType;
import com.flowsuite.enums.NotificationType;
import com.flowsuite.enums.ProjectStatus;
import com.flowsuite.exception.BadRequestException;
import com.flowsuite.exception.DuplicateResourceException;
import com.flowsuite.exception.PlanLimitExceededException;
import com.flowsuite.exception.ResourceNotFoundException;
import com.flowsuite.repository.OrganizationRepository;
import com.flowsuite.repository.ProjectRepository;
import com.flowsuite.repository.TaskRepository;
import com.flowsuite.repository.UserRepository;
import com.flowsuite.security.TenantContext;
import com.flowsuite.util.PlanLimitPolicy;
import com.flowsuite.util.SortValidationUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProjectService {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id", "name", "code", "status", "startDate", "dueDate", "createdAt", "updatedAt"
    );

    private final ProjectRepository projectRepository;
    private final TaskRepository taskRepository;
    private final OrganizationRepository organizationRepository;
    private final UserRepository userRepository;
    private final AuditLogService auditLogService;
    private final NotificationService notificationService;

    @Transactional
    public ProjectResponse createProject(CreateProjectRequest request) {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Long currentUserId = TenantContext.getCurrentUserId();

        Organization organization = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));

        int maxProjects = PlanLimitPolicy.getMaxProjects(organization.getPlan());
        long currentProjectCount = projectRepository.countByOrganizationId(organizationId);
        if (currentProjectCount >= maxProjects) {
            throw new PlanLimitExceededException(
                    "Project limit reached for " + organization.getPlan() + " plan (max " + maxProjects + " projects)"
            );
        }

        String normalizedCode = normalizeCode(request.code());
        if (projectRepository.existsByOrganizationIdAndCodeIgnoreCase(organizationId, normalizedCode)) {
            throw new DuplicateResourceException("A project with code '" + normalizedCode + "' already exists in this workspace");
        }

        validateDateRange(request.startDate(), request.dueDate());

        User creator = userRepository.findByIdAndOrganizationId(currentUserId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        Project project = Project.builder()
                .organization(organization)
                .name(request.name().trim())
                .code(normalizedCode)
                .description(trimToNull(request.description()))
                .status(request.status() != null ? request.status() : ProjectStatus.ACTIVE)
                .createdBy(creator)
                .startDate(request.startDate())
                .dueDate(request.dueDate())
                .build();

        Project saved = projectRepository.save(project);
        auditLogService.recordCurrentActorEvent(
                AuditAction.PROJECT_CREATED,
                AuditEntityType.PROJECT,
                saved.getId(),
                "Created project '" + saved.getName() + "' (" + saved.getCode() + ")"
        );
        notificationService.notifyProjectEvent(
                organizationId,
                saved.getId(),
                saved.getName(),
                saved.getCode(),
                saved.getStatus().name(),
                NotificationType.PROJECT_CREATED,
                creator.getFullName() + " created project '" + saved.getName() + "' (" + saved.getCode() + ").",
                currentUserId
        );
        log.info("Created projectId={} code={} organizationId={}", saved.getId(), saved.getCode(), organizationId);
        return ProjectResponse.from(saved, 0L);
    }

    @Transactional(readOnly = true)
    public PagedResponse<ProjectResponse> getProjects(ProjectStatus status, String search, Pageable pageable) {
        SortValidationUtil.validateSort(pageable, ALLOWED_SORT_FIELDS);
        Long organizationId = TenantContext.getCurrentOrganizationId();
        String normalizedSearch = trimToNull(search);

        Page<Project> page = projectRepository.findAllByOrganizationIdWithFilters(
                organizationId,
                status,
                normalizedSearch,
                pageable
        );

        Map<Long, Long> taskCounts = fetchTaskCounts(organizationId, page.getContent());
        Page<ProjectResponse> mapped = page.map(project ->
                ProjectResponse.from(project, taskCounts.getOrDefault(project.getId(), 0L))
        );
        return PagedResponse.from(mapped);
    }

    @Transactional(readOnly = true)
    public ProjectResponse getProject(Long projectId) {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Project project = projectRepository.findByIdAndOrganizationId(projectId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));
        long taskCount = taskRepository.countByOrganizationIdAndProjectId(organizationId, projectId);
        return ProjectResponse.from(project, taskCount);
    }

    @Transactional
    public ProjectResponse updateProject(Long projectId, UpdateProjectRequest request) {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Long currentUserId = TenantContext.getCurrentUserId();
        Project project = projectRepository.findByIdAndOrganizationId(projectId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));

        String normalizedCode = normalizeCode(request.code());
        if (projectRepository.existsByOrganizationIdAndCodeIgnoreCaseAndIdNot(organizationId, normalizedCode, projectId)) {
            throw new DuplicateResourceException("A project with code '" + normalizedCode + "' already exists in this workspace");
        }

        validateDateRange(request.startDate(), request.dueDate());

        project.setName(request.name().trim());
        project.setCode(normalizedCode);
        project.setDescription(trimToNull(request.description()));
        if (request.status() != null) {
            project.setStatus(request.status());
        }
        project.setStartDate(request.startDate());
        project.setDueDate(request.dueDate());

        Project saved = projectRepository.save(project);
        auditLogService.recordCurrentActorEvent(
                AuditAction.PROJECT_UPDATED,
                AuditEntityType.PROJECT,
                saved.getId(),
                "Updated project '" + saved.getName() + "' (" + saved.getCode() + ")"
        );
        notificationService.notifyProjectEvent(
                organizationId,
                saved.getId(),
                saved.getName(),
                saved.getCode(),
                saved.getStatus().name(),
                NotificationType.PROJECT_UPDATED,
                "Project '" + saved.getName() + "' (" + saved.getCode() + ") was updated.",
                currentUserId
        );
        long taskCount = taskRepository.countByOrganizationIdAndProjectId(organizationId, projectId);
        return ProjectResponse.from(saved, taskCount);
    }

    @Transactional
    public ProjectResponse updateProjectStatus(Long projectId, UpdateProjectStatusRequest request) {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Long currentUserId = TenantContext.getCurrentUserId();
        Project project = projectRepository.findByIdAndOrganizationId(projectId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));

        project.setStatus(request.status());
        Project saved = projectRepository.save(project);
        auditLogService.recordCurrentActorEvent(
                AuditAction.PROJECT_STATUS_UPDATED,
                AuditEntityType.PROJECT,
                saved.getId(),
                "Changed project '" + saved.getCode() + "' status to " + saved.getStatus()
        );
        notificationService.notifyProjectEvent(
                organizationId,
                saved.getId(),
                saved.getName(),
                saved.getCode(),
                saved.getStatus().name(),
                NotificationType.PROJECT_UPDATED,
                "Project '" + saved.getName() + "' (" + saved.getCode() + ") status changed to " + saved.getStatus() + ".",
                currentUserId
        );
        long taskCount = taskRepository.countByOrganizationIdAndProjectId(organizationId, projectId);
        return ProjectResponse.from(saved, taskCount);
    }

    @Transactional
    public void deleteProject(Long projectId) {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Project project = projectRepository.findByIdAndOrganizationId(projectId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));

        String projectCode = project.getCode();
        taskRepository.deleteAllByOrganizationIdAndProjectId(organizationId, projectId);
        projectRepository.delete(project);
        auditLogService.recordCurrentActorEvent(
                AuditAction.PROJECT_DELETED,
                AuditEntityType.PROJECT,
                projectId,
                "Deleted project '" + projectCode + "'"
        );
        log.info("Deleted projectId={} organizationId={}", projectId, organizationId);
    }

    private Map<Long, Long> fetchTaskCounts(Long organizationId, List<Project> projects) {
        if (projects.isEmpty()) {
            return Map.of();
        }
        List<Long> projectIds = projects.stream().map(Project::getId).toList();
        List<Object[]> rows = taskRepository.countByOrganizationIdAndProjectIds(organizationId, projectIds);
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : rows) {
            counts.put((Long) row[0], (Long) row[1]);
        }
        return counts;
    }

    private void validateDateRange(LocalDate startDate, LocalDate dueDate) {
        if (startDate != null && dueDate != null && dueDate.isBefore(startDate)) {
            throw new BadRequestException("Due date cannot be earlier than start date");
        }
    }

    private String normalizeCode(String code) {
        return code.trim().toUpperCase(Locale.ROOT);
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
