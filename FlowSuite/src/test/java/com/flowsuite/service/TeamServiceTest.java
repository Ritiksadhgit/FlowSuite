package com.flowsuite.service;

import com.flowsuite.dto.AcceptInvitationRequest;
import com.flowsuite.dto.AuthResponse;
import com.flowsuite.dto.InviteTeamMemberRequest;
import com.flowsuite.dto.OrganizationResponse;
import com.flowsuite.dto.TeamInvitationResponse;
import com.flowsuite.dto.UpdateMemberRoleRequest;
import com.flowsuite.dto.UpdateMemberStatusRequest;
import com.flowsuite.dto.UserResponse;
import com.flowsuite.entity.Organization;
import com.flowsuite.entity.TeamInvitation;
import com.flowsuite.entity.User;
import com.flowsuite.enums.InvitationStatus;
import com.flowsuite.enums.Role;
import com.flowsuite.enums.SubscriptionPlan;
import com.flowsuite.exception.BadRequestException;
import com.flowsuite.exception.ForbiddenException;
import com.flowsuite.exception.InvalidTokenException;
import com.flowsuite.exception.PlanLimitExceededException;
import com.flowsuite.repository.OrganizationRepository;
import com.flowsuite.repository.RefreshTokenRepository;
import com.flowsuite.repository.TeamInvitationRepository;
import com.flowsuite.repository.UserRepository;
import com.flowsuite.security.UserPrincipal;
import com.flowsuite.util.TokenHashUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TeamServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private OrganizationRepository organizationRepository;
    @Mock
    private TeamInvitationRepository teamInvitationRepository;
    @Mock
    private RefreshTokenRepository refreshTokenRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private AuthService authService;
    @Mock
    private AuditLogService auditLogService;
    @Mock
    private NotificationService notificationService;

    @InjectMocks
    private TeamService teamService;

    private Organization org;
    private User owner;
    private User admin;
    private User member;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(teamService, "invitationExpirationMs", 604_800_000L);
        ReflectionTestUtils.setField(teamService, "exposeInviteTokenInResponse", true);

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

        admin = User.builder()
                .id(11L)
                .organization(org)
                .fullName("Admin User")
                .email("admin@acme.com")
                .passwordHash("hash")
                .role(Role.ADMIN)
                .active(true)
                .build();

        member = User.builder()
                .id(12L)
                .organization(org)
                .fullName("Member User")
                .email("member@acme.com")
                .passwordHash("hash")
                .role(Role.MEMBER)
                .active(true)
                .build();

        authenticateAs(owner);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void inviteMemberRejectsOwnerRoleAndAdminInvitingAdmin() {
        assertThatThrownBy(() -> teamService.inviteMember(new InviteTeamMemberRequest("x@acme.com", Role.OWNER)))
                .isInstanceOf(ForbiddenException.class);

        authenticateAs(admin);
        assertThatThrownBy(() -> teamService.inviteMember(new InviteTeamMemberRequest("x@acme.com", Role.ADMIN)))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void inviteMemberEnforcesFreePlanSeatLimit() {
        when(userRepository.existsByEmailIgnoreCase("new@acme.com")).thenReturn(false);
        when(teamInvitationRepository.existsByOrganizationIdAndEmailIgnoreCaseAndStatus(
                1L, "new@acme.com", InvitationStatus.PENDING)).thenReturn(false);
        when(organizationRepository.findById(1L)).thenReturn(Optional.of(org));
        when(userRepository.countByOrganizationIdAndActiveTrue(1L)).thenReturn(2L);
        when(teamInvitationRepository.countByOrganizationIdAndStatus(1L, InvitationStatus.PENDING)).thenReturn(1L);

        assertThatThrownBy(() -> teamService.inviteMember(new InviteTeamMemberRequest("new@acme.com", Role.MEMBER)))
                .isInstanceOf(PlanLimitExceededException.class)
                .hasMessageContaining("FREE");
    }

    @Test
    void inviteMemberCreatesPendingInvitationWithHashedToken() {
        when(userRepository.existsByEmailIgnoreCase("invitee@acme.com")).thenReturn(false);
        when(teamInvitationRepository.existsByOrganizationIdAndEmailIgnoreCaseAndStatus(
                1L, "invitee@acme.com", InvitationStatus.PENDING)).thenReturn(false);
        when(organizationRepository.findById(1L)).thenReturn(Optional.of(org));
        when(userRepository.countByOrganizationIdAndActiveTrue(1L)).thenReturn(1L);
        when(teamInvitationRepository.countByOrganizationIdAndStatus(1L, InvitationStatus.PENDING)).thenReturn(0L);
        when(userRepository.findByIdAndOrganizationId(10L, 1L)).thenReturn(Optional.of(owner));
        when(teamInvitationRepository.save(any(TeamInvitation.class))).thenAnswer(invocation -> {
            TeamInvitation inv = invocation.getArgument(0);
            inv.setId(99L);
            return inv;
        });

        TeamInvitationResponse response = teamService.inviteMember(
                new InviteTeamMemberRequest("Invitee@Acme.com", Role.MANAGER)
        );

        assertThat(response.id()).isEqualTo(99L);
        assertThat(response.email()).isEqualTo("invitee@acme.com");
        assertThat(response.role()).isEqualTo(Role.MANAGER);
        assertThat(response.status()).isEqualTo(InvitationStatus.PENDING);
        assertThat(response.inviteToken()).isNotBlank();
    }

    @Test
    void acceptInvitationCreatesUserMarksAcceptedAndIssuesTokens() {
        String rawToken = "valid-invite-token";
        TeamInvitation invitation = TeamInvitation.builder()
                .id(99L)
                .organization(org)
                .email("invitee@acme.com")
                .role(Role.MANAGER)
                .tokenHash(TokenHashUtil.sha256Hex(rawToken))
                .status(InvitationStatus.PENDING)
                .invitedBy(owner)
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();

        when(teamInvitationRepository.findByTokenHashWithOrganization(TokenHashUtil.sha256Hex(rawToken)))
                .thenReturn(Optional.of(invitation));
        when(userRepository.existsByEmailIgnoreCase("invitee@acme.com")).thenReturn(false);
        when(userRepository.countByOrganizationIdAndActiveTrue(1L)).thenReturn(1L);
        when(passwordEncoder.encode("StrongPass123!")).thenReturn("encoded");
        when(userRepository.save(any(User.class))).thenReturn(member);
        when(authService.issueTokenPairForUser(member, org)).thenReturn(new AuthResponse(
                "access", "refresh", "Bearer", 900L, UserResponse.from(member), OrganizationResponse.from(org)
        ));

        AuthResponse response = teamService.acceptInvitation(
                new AcceptInvitationRequest(rawToken, "Invitee Name", "StrongPass123!")
        );

        assertThat(invitation.getStatus()).isEqualTo(InvitationStatus.ACCEPTED);
        assertThat(invitation.getAcceptedAt()).isNotNull();
        assertThat(response.accessToken()).isEqualTo("access");
    }

    @Test
    void acceptInvitationRejectsExpiredToken() {
        String rawToken = "expired-token";
        TeamInvitation invitation = TeamInvitation.builder()
                .id(99L)
                .organization(org)
                .email("invitee@acme.com")
                .role(Role.MEMBER)
                .tokenHash(TokenHashUtil.sha256Hex(rawToken))
                .status(InvitationStatus.PENDING)
                .invitedBy(owner)
                .expiresAt(Instant.now().minusSeconds(60))
                .build();

        when(teamInvitationRepository.findByTokenHashWithOrganization(TokenHashUtil.sha256Hex(rawToken)))
                .thenReturn(Optional.of(invitation));

        assertThatThrownBy(() -> teamService.acceptInvitation(
                new AcceptInvitationRequest(rawToken, "Invitee", "StrongPass123!")))
                .isInstanceOf(InvalidTokenException.class);
        assertThat(invitation.getStatus()).isEqualTo(InvitationStatus.EXPIRED);
    }

    @Test
    void updateMemberRoleRejectsSelfChangeAndOwnerModification() {
        assertThatThrownBy(() -> teamService.updateMemberRole(10L, new UpdateMemberRoleRequest(Role.ADMIN)))
                .isInstanceOf(BadRequestException.class);

        authenticateAs(admin);
        when(userRepository.findByIdAndOrganizationId(10L, 1L)).thenReturn(Optional.of(owner));
        assertThatThrownBy(() -> teamService.updateMemberRole(10L, new UpdateMemberRoleRequest(Role.MEMBER)))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void deactivateMemberRevokesAllActiveRefreshTokens() {
        when(userRepository.findByIdAndOrganizationId(12L, 1L)).thenReturn(Optional.of(member));
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UserResponse response = teamService.updateMemberStatus(12L, new UpdateMemberStatusRequest(false));

        assertThat(response.active()).isFalse();
        verify(refreshTokenRepository).revokeAllActiveByUserIdAndOrganizationId(12L, 1L);
    }

    private void authenticateAs(User user) {
        UserPrincipal principal = UserPrincipal.from(user);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );
    }
}
