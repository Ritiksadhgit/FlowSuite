package com.flowsuite.service;

import com.flowsuite.dto.CreateTaskRequest;
import com.flowsuite.dto.TaskResponse;
import com.flowsuite.dto.UpdateTaskStatusRequest;
import com.flowsuite.entity.Organization;
import com.flowsuite.entity.Project;
import com.flowsuite.entity.Task;
import com.flowsuite.entity.User;
import com.flowsuite.enums.ProjectStatus;
import com.flowsuite.enums.Role;
import com.flowsuite.enums.SubscriptionPlan;
import com.flowsuite.enums.TaskPriority;
import com.flowsuite.enums.TaskStatus;
import com.flowsuite.exception.BadRequestException;
import com.flowsuite.exception.ForbiddenException;
import com.flowsuite.exception.ResourceNotFoundException;
import com.flowsuite.repository.ProjectRepository;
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
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TaskServiceTest {

    @Mock
    private TaskRepository taskRepository;
    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private AuditLogService auditLogService;
    @Mock
    private NotificationService notificationService;

    @InjectMocks
    private TaskService taskService;

    private Organization org;
    private User manager;
    private User member;
    private Project project;

    @BeforeEach
    void setUp() {
        org = Organization.builder()
                .id(1L)
                .name("Acme")
                .slug("acme")
                .plan(SubscriptionPlan.FREE)
                .active(true)
                .build();

        manager = User.builder()
                .id(10L)
                .organization(org)
                .fullName("Manager One")
                .email("manager@acme.com")
                .passwordHash("hash")
                .role(Role.MANAGER)
                .active(true)
                .build();

        member = User.builder()
                .id(20L)
                .organization(org)
                .fullName("Member One")
                .email("member@acme.com")
                .passwordHash("hash")
                .role(Role.MEMBER)
                .active(true)
                .build();

        project = Project.builder()
                .id(50L)
                .organization(org)
                .name("Core App")
                .code("CORE")
                .status(ProjectStatus.ACTIVE)
                .createdBy(manager)
                .build();

        authenticateAs(manager);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createTaskRejectsCrossTenantProject() {
        when(projectRepository.findByIdAndOrganizationId(999L, 1L)).thenReturn(Optional.empty());

        CreateTaskRequest request = new CreateTaskRequest(999L, "Secret Task", null, null, null, null, null);

        assertThatThrownBy(() -> taskService.createTask(null, request))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void createTaskRejectsCrossTenantOrMissingAssignee() {
        when(projectRepository.findByIdAndOrganizationId(50L, 1L)).thenReturn(Optional.of(project));
        when(userRepository.findByIdAndOrganizationId(10L, 1L)).thenReturn(Optional.of(manager));
        when(userRepository.findByIdAndOrganizationId(888L, 1L)).thenReturn(Optional.empty());

        CreateTaskRequest request = new CreateTaskRequest(50L, "Task Title", null, null, null, 888L, null);

        assertThatThrownBy(() -> taskService.createTask(null, request))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Assignee");
    }

    @Test
    void createTaskRejectsInactiveAssignee() {
        member.setActive(false);
        when(projectRepository.findByIdAndOrganizationId(50L, 1L)).thenReturn(Optional.of(project));
        when(userRepository.findByIdAndOrganizationId(10L, 1L)).thenReturn(Optional.of(manager));
        when(userRepository.findByIdAndOrganizationId(20L, 1L)).thenReturn(Optional.of(member));

        CreateTaskRequest request = new CreateTaskRequest(50L, "Task Title", null, null, null, 20L, null);

        assertThatThrownBy(() -> taskService.createTask(null, request))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void memberCanUpdateStatusOfAssignedTask() {
        authenticateAs(member);
        Task task = Task.builder()
                .id(70L)
                .organization(org)
                .project(project)
                .title("Implement JWT")
                .status(TaskStatus.TODO)
                .priority(TaskPriority.HIGH)
                .assignee(member)
                .createdBy(manager)
                .build();

        when(taskRepository.findByIdAndOrganizationId(70L, 1L)).thenReturn(Optional.of(task));
        when(taskRepository.save(any(Task.class))).thenAnswer(invocation -> invocation.getArgument(0));

        TaskResponse response = taskService.updateTaskStatus(70L, new UpdateTaskStatusRequest(TaskStatus.IN_PROGRESS));

        assertThat(response.status()).isEqualTo(TaskStatus.IN_PROGRESS);
    }

    @Test
    void memberCannotUpdateStatusOfUnassignedTaskCreatedBySomeoneElse() {
        authenticateAs(member);
        Task task = Task.builder()
                .id(71L)
                .organization(org)
                .project(project)
                .title("Manager Only Task")
                .status(TaskStatus.TODO)
                .priority(TaskPriority.MEDIUM)
                .assignee(null)
                .createdBy(manager)
                .build();

        when(taskRepository.findByIdAndOrganizationId(71L, 1L)).thenReturn(Optional.of(task));

        assertThatThrownBy(() -> taskService.updateTaskStatus(71L, new UpdateTaskStatusRequest(TaskStatus.DONE)))
                .isInstanceOf(ForbiddenException.class);
    }

    private void authenticateAs(User user) {
        UserPrincipal principal = UserPrincipal.from(user);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );
    }
}
