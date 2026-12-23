package com.flowsuite.service;

import com.flowsuite.dto.CreateTaskRequest;
import com.flowsuite.dto.PagedResponse;
import com.flowsuite.dto.TaskResponse;
import com.flowsuite.dto.UpdateTaskRequest;
import com.flowsuite.dto.UpdateTaskStatusRequest;
import com.flowsuite.entity.Project;
import com.flowsuite.entity.Task;
import com.flowsuite.entity.User;
import com.flowsuite.enums.AuditAction;
import com.flowsuite.enums.AuditEntityType;
import com.flowsuite.enums.Role;
import com.flowsuite.enums.TaskPriority;
import com.flowsuite.enums.TaskStatus;
import com.flowsuite.exception.BadRequestException;
import com.flowsuite.exception.ForbiddenException;
import com.flowsuite.exception.ResourceNotFoundException;
import com.flowsuite.repository.ProjectRepository;
import com.flowsuite.repository.TaskRepository;
import com.flowsuite.repository.UserRepository;
import com.flowsuite.security.TenantContext;
import com.flowsuite.util.SortValidationUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class TaskService {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id", "title", "status", "priority", "dueDate", "createdAt", "updatedAt"
    );

    private final TaskRepository taskRepository;
    private final ProjectRepository projectRepository;
    private final UserRepository userRepository;
    private final AuditLogService auditLogService;
    private final NotificationService notificationService;

    @Transactional
    public TaskResponse createTask(Long explicitProjectId, CreateTaskRequest request) {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Long currentUserId = TenantContext.getCurrentUserId();

        Long targetProjectId = explicitProjectId != null ? explicitProjectId : request.projectId();
        if (targetProjectId == null) {
            throw new BadRequestException("Project ID is required");
        }

        Project project = projectRepository.findByIdAndOrganizationId(targetProjectId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));

        User creator = userRepository.findByIdAndOrganizationId(currentUserId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        User assignee = resolveAssignee(request.assigneeId(), organizationId);

        Task task = Task.builder()
                .organization(project.getOrganization())
                .project(project)
                .title(request.title().trim())
                .description(trimToNull(request.description()))
                .status(request.status() != null ? request.status() : TaskStatus.TODO)
                .priority(request.priority() != null ? request.priority() : TaskPriority.MEDIUM)
                .assignee(assignee)
                .createdBy(creator)
                .dueDate(request.dueDate())
                .build();

        Task saved = taskRepository.save(task);
        auditLogService.recordCurrentActorEvent(
                AuditAction.TASK_CREATED,
                AuditEntityType.TASK,
                saved.getId(),
                "Created task '" + saved.getTitle() + "' in project '" + project.getCode() + "'"
        );
        if (assignee != null) {
            notificationService.notifyTaskAssigned(
                    organizationId,
                    saved.getId(),
                    saved.getTitle(),
                    project.getCode(),
                    project.getName(),
                    saved.getPriority().name(),
                    saved.getDueDate() != null ? saved.getDueDate().toString() : null,
                    assignee.getId(),
                    assignee.getEmail(),
                    assignee.getFullName()
            );
        }
        log.info("Created taskId={} projectId={} organizationId={}", saved.getId(), project.getId(), organizationId);
        return TaskResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public PagedResponse<TaskResponse> getTasks(
            Long projectId,
            TaskStatus status,
            TaskPriority priority,
            Long assigneeId,
            String search,
            Pageable pageable
    ) {
        SortValidationUtil.validateSort(pageable, ALLOWED_SORT_FIELDS);
        Long organizationId = TenantContext.getCurrentOrganizationId();
        if (projectId != null) {
            projectRepository.findByIdAndOrganizationId(projectId, organizationId)
                    .orElseThrow(() -> new ResourceNotFoundException("Project not found"));
        }

        Page<Task> page = taskRepository.findAllByOrganizationIdWithFilters(
                organizationId,
                projectId,
                status,
                priority,
                assigneeId,
                trimToNull(search),
                pageable
        );
        return PagedResponse.from(page.map(TaskResponse::from));
    }

    @Transactional(readOnly = true)
    public TaskResponse getTask(Long taskId) {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Task task = taskRepository.findByIdAndOrganizationId(taskId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found"));
        return TaskResponse.from(task);
    }

    @Transactional
    public TaskResponse updateTask(Long taskId, UpdateTaskRequest request) {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Long currentUserId = TenantContext.getCurrentUserId();
        Task task = taskRepository.findByIdAndOrganizationId(taskId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found"));

        Long previousAssigneeId = task.getAssignee() != null ? task.getAssignee().getId() : null;
        TaskStatus previousStatus = task.getStatus();
        User assignee = resolveAssignee(request.assigneeId(), organizationId);

        task.setTitle(request.title().trim());
        task.setDescription(trimToNull(request.description()));
        if (request.status() != null) {
            task.setStatus(request.status());
        }
        if (request.priority() != null) {
            task.setPriority(request.priority());
        }
        task.setAssignee(assignee);
        task.setDueDate(request.dueDate());

        Task saved = taskRepository.save(task);
        auditLogService.recordCurrentActorEvent(
                AuditAction.TASK_UPDATED,
                AuditEntityType.TASK,
                saved.getId(),
                "Updated task '" + saved.getTitle() + "'"
        );
        if (assignee != null && !assignee.getId().equals(previousAssigneeId)) {
            notificationService.notifyTaskAssigned(
                    organizationId,
                    saved.getId(),
                    saved.getTitle(),
                    saved.getProject().getCode(),
                    saved.getProject().getName(),
                    saved.getPriority().name(),
                    saved.getDueDate() != null ? saved.getDueDate().toString() : null,
                    assignee.getId(),
                    assignee.getEmail(),
                    assignee.getFullName()
            );
        }
        if (saved.getStatus() != previousStatus) {
            notificationService.notifyTaskStatusUpdated(
                    organizationId,
                    saved.getId(),
                    saved.getTitle(),
                    saved.getProject().getCode(),
                    saved.getStatus().name(),
                    currentUserId,
                    saved.getCreatedBy().getId(),
                    assignee != null ? assignee.getId() : null
            );
        }
        return TaskResponse.from(saved);
    }

    @Transactional
    public TaskResponse updateTaskStatus(Long taskId, UpdateTaskStatusRequest request) {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Long currentUserId = TenantContext.getCurrentUserId();
        Role currentRole = TenantContext.getCurrentRole();

        Task task = taskRepository.findByIdAndOrganizationId(taskId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found"));

        if (currentRole == Role.MEMBER && !isTaskOwnedOrAssignedToUser(task, currentUserId)) {
            throw new ForbiddenException("Members can only update the status of tasks assigned to or created by them");
        }

        task.setStatus(request.status());
        Task saved = taskRepository.save(task);
        auditLogService.recordCurrentActorEvent(
                AuditAction.TASK_STATUS_UPDATED,
                AuditEntityType.TASK,
                saved.getId(),
                "Changed task '" + saved.getTitle() + "' status to " + saved.getStatus()
        );
        notificationService.notifyTaskStatusUpdated(
                organizationId,
                saved.getId(),
                saved.getTitle(),
                saved.getProject().getCode(),
                saved.getStatus().name(),
                currentUserId,
                saved.getCreatedBy().getId(),
                saved.getAssignee() != null ? saved.getAssignee().getId() : null
        );
        return TaskResponse.from(saved);
    }

    @Transactional
    public void deleteTask(Long taskId) {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Task task = taskRepository.findByIdAndOrganizationId(taskId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found"));
        String title = task.getTitle();
        taskRepository.delete(task);
        auditLogService.recordCurrentActorEvent(
                AuditAction.TASK_DELETED,
                AuditEntityType.TASK,
                taskId,
                "Deleted task '" + title + "'"
        );
        log.info("Deleted taskId={} organizationId={}", taskId, organizationId);
    }

    private User resolveAssignee(Long assigneeId, Long organizationId) {
        if (assigneeId == null) {
            return null;
        }
        User assignee = userRepository.findByIdAndOrganizationId(assigneeId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Assignee not found in your organization"));
        if (!assignee.isActive()) {
            throw new BadRequestException("Cannot assign task to an inactive user");
        }
        return assignee;
    }

    private boolean isTaskOwnedOrAssignedToUser(Task task, Long userId) {
        boolean isCreator = task.getCreatedBy().getId().equals(userId);
        boolean isAssignee = task.getAssignee() != null && task.getAssignee().getId().equals(userId);
        return isCreator || isAssignee;
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
