package com.flowsuite.service;

import com.flowsuite.dto.CreateProjectRequest;
import com.flowsuite.dto.ProjectResponse;
import com.flowsuite.dto.UpdateProjectRequest;
import com.flowsuite.entity.Organization;
import com.flowsuite.entity.Project;
import com.flowsuite.entity.User;
import com.flowsuite.enums.ProjectStatus;
import com.flowsuite.enums.Role;
import com.flowsuite.enums.SubscriptionPlan;
import com.flowsuite.exception.BadRequestException;
import com.flowsuite.exception.DuplicateResourceException;
import com.flowsuite.exception.PlanLimitExceededException;
import com.flowsuite.exception.ResourceNotFoundException;
import com.flowsuite.repository.OrganizationRepository;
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

import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProjectServiceTest {

    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private TaskRepository taskRepository;
    @Mock
    private OrganizationRepository organizationRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private AuditLogService auditLogService;
    @Mock
    private NotificationService notificationService;

    @InjectMocks
    private ProjectService projectService;

    private Organization org;
    private User owner;

    @BeforeEach
    void setUp() {
        org = Organization.builder()
                .id(1L)
                .name("Acme")
                .slug("acme")
                .plan(SubscriptionPlan.FREE)
                .active(true)
                .build();

        owner = User.builder()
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
    void createProjectNormalizesCodeAndPersists() {
        CreateProjectRequest request = new CreateProjectRequest(
                "  FlowSuite Core  ",
                "fs-core",
                "Main workspace build",
                null,
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 31)
        );

        when(organizationRepository.findById(1L)).thenReturn(Optional.of(org));
        when(projectRepository.countByOrganizationId(1L)).thenReturn(0L);
        when(projectRepository.existsByOrganizationIdAndCodeIgnoreCase(1L, "FS-CORE")).thenReturn(false);
        when(userRepository.findByIdAndOrganizationId(10L, 1L)).thenReturn(Optional.of(owner));
        when(projectRepository.save(any(Project.class))).thenAnswer(invocation -> {
            Project saved = invocation.getArgument(0);
            saved.setId(100L);
            return saved;
        });

        ProjectResponse response = projectService.createProject(request);

        assertThat(response.id()).isEqualTo(100L);
        assertThat(response.organizationId()).isEqualTo(1L);
        assertThat(response.name()).isEqualTo("FlowSuite Core");
        assertThat(response.code()).isEqualTo("FS-CORE");
        assertThat(response.status()).isEqualTo(ProjectStatus.ACTIVE);
    }

    @Test
    void createProjectEnforcesFreePlanLimit() {
        when(organizationRepository.findById(1L)).thenReturn(Optional.of(org));
        when(projectRepository.countByOrganizationId(1L)).thenReturn(2L);

        CreateProjectRequest request = new CreateProjectRequest(
                "Third Project",
                "THIRD",
                null,
                ProjectStatus.PLANNED,
                null,
                null
        );

        assertThatThrownBy(() -> projectService.createProject(request))
                .isInstanceOf(PlanLimitExceededException.class)
                .hasMessageContaining("FREE");
    }

    @Test
    void createProjectRejectsDuplicateCodeWithinOrganization() {
        when(organizationRepository.findById(1L)).thenReturn(Optional.of(org));
        when(projectRepository.countByOrganizationId(1L)).thenReturn(1L);
        when(projectRepository.existsByOrganizationIdAndCodeIgnoreCase(1L, "DUP")).thenReturn(true);

        CreateProjectRequest request = new CreateProjectRequest("Dup", "dup", null, null, null, null);

        assertThatThrownBy(() -> projectService.createProject(request))
                .isInstanceOf(DuplicateResourceException.class);
    }

    @Test
    void createProjectRejectsDueDateBeforeStartDate() {
        when(organizationRepository.findById(1L)).thenReturn(Optional.of(org));
        when(projectRepository.countByOrganizationId(1L)).thenReturn(0L);
        when(projectRepository.existsByOrganizationIdAndCodeIgnoreCase(1L, "DATE1")).thenReturn(false);

        CreateProjectRequest request = new CreateProjectRequest(
                "Invalid Dates",
                "DATE1",
                null,
                null,
                LocalDate.of(2026, 12, 20),
                LocalDate.of(2026, 12, 10)
        );

        assertThatThrownBy(() -> projectService.createProject(request))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void updateProjectThrowsWhenNotFoundInCurrentTenant() {
        when(projectRepository.findByIdAndOrganizationId(77L, 1L)).thenReturn(Optional.empty());

        UpdateProjectRequest request = new UpdateProjectRequest("Name", "CODE", null, ProjectStatus.ACTIVE, null, null);

        assertThatThrownBy(() -> projectService.updateProject(77L, request))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void deleteProjectRemovesScopedTasksBeforeDeletingProject() {
        Project project = Project.builder()
                .id(55L)
                .organization(org)
                .name("Cleanup")
                .code("CLN")
                .status(ProjectStatus.ACTIVE)
                .createdBy(owner)
                .build();
        when(projectRepository.findByIdAndOrganizationId(55L, 1L)).thenReturn(Optional.of(project));

        projectService.deleteProject(55L);

        verify(taskRepository).deleteAllByOrganizationIdAndProjectId(1L, 55L);
        verify(projectRepository).delete(project);
    }
}
