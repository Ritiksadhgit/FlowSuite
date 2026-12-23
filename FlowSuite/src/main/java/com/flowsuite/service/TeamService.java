package com.flowsuite.service;

import com.flowsuite.dto.AcceptInvitationRequest;
import com.flowsuite.dto.AuthResponse;
import com.flowsuite.dto.InviteTeamMemberRequest;
import com.flowsuite.dto.PagedResponse;
import com.flowsuite.dto.TeamInvitationResponse;
import com.flowsuite.dto.UpdateMemberRoleRequest;
import com.flowsuite.dto.UpdateMemberStatusRequest;
import com.flowsuite.dto.UserResponse;
import com.flowsuite.entity.Organization;
import com.flowsuite.entity.TeamInvitation;
import com.flowsuite.entity.User;
import com.flowsuite.enums.AuditAction;
import com.flowsuite.enums.AuditEntityType;
import com.flowsuite.enums.InvitationStatus;
import com.flowsuite.enums.Role;
import com.flowsuite.exception.BadRequestException;
import com.flowsuite.exception.DuplicateResourceException;
import com.flowsuite.exception.ForbiddenException;
import com.flowsuite.exception.InvalidTokenException;
import com.flowsuite.exception.PlanLimitExceededException;
import com.flowsuite.exception.ResourceNotFoundException;
import com.flowsuite.repository.OrganizationRepository;
import com.flowsuite.repository.RefreshTokenRepository;
import com.flowsuite.repository.TeamInvitationRepository;
import com.flowsuite.repository.UserRepository;
import com.flowsuite.security.TenantContext;
import com.flowsuite.util.PlanLimitPolicy;
import com.flowsuite.util.SortValidationUtil;
import com.flowsuite.util.TokenHashUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.Locale;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class TeamService {

    private static final Set<String> ALLOWED_MEMBER_SORT_FIELDS = Set.of(
            "id", "fullName", "email", "role", "active", "createdAt"
    );
    private static final Set<String> ALLOWED_INVITATION_SORT_FIELDS = Set.of(
            "id", "email", "role", "status", "expiresAt", "createdAt"
    );

    private final UserRepository userRepository;
    private final OrganizationRepository organizationRepository;
    private final TeamInvitationRepository teamInvitationRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthService authService;
    private final AuditLogService auditLogService;
    private final NotificationService notificationService;

    @Value("${app.team.invitation-expiration-ms:604800000}")
    private long invitationExpirationMs;

    @Value("${app.team.expose-invite-token-in-response:false}")
    private boolean exposeInviteTokenInResponse;

    @Transactional(readOnly = true)
    public PagedResponse<UserResponse> getMembers(Role role, Boolean active, String search, Pageable pageable) {
        SortValidationUtil.validateSort(pageable, ALLOWED_MEMBER_SORT_FIELDS);
        Long organizationId = TenantContext.getCurrentOrganizationId();
        String normalizedSearch = StringUtils.hasText(search) ? search.trim() : null;

        Page<User> page = userRepository.findAllByOrganizationIdWithFilters(
                organizationId,
                role,
                active,
                normalizedSearch,
                pageable
        );
        return PagedResponse.from(page.map(UserResponse::from));
    }

    @Transactional(readOnly = true)
    public UserResponse getMember(Long memberId) {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        User member = userRepository.findByIdAndOrganizationId(memberId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Team member not found"));
        return UserResponse.from(member);
    }

    @Transactional
    public TeamInvitationResponse inviteMember(InviteTeamMemberRequest request) {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Long currentUserId = TenantContext.getCurrentUserId();
        Role actorRole = TenantContext.getCurrentRole();

        validateTargetRoleAssignment(actorRole, request.role());

        String normalizedEmail = normalizeEmail(request.email());
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new DuplicateResourceException("A user with this email already exists");
        }
        if (teamInvitationRepository.existsByOrganizationIdAndEmailIgnoreCaseAndStatus(
                organizationId, normalizedEmail, InvitationStatus.PENDING)) {
            throw new DuplicateResourceException("A pending invitation already exists for this email");
        }

        Organization organization = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));

        int maxSeats = PlanLimitPolicy.getMaxSeats(organization.getPlan());
        long activeSeats = userRepository.countByOrganizationIdAndActiveTrue(organizationId);
        long pendingInvites = teamInvitationRepository.countByOrganizationIdAndStatus(organizationId, InvitationStatus.PENDING);
        if (activeSeats + pendingInvites >= maxSeats) {
            throw new PlanLimitExceededException(
                    "Seat limit reached for " + organization.getPlan() + " plan (max " + maxSeats + " seats)"
            );
        }

        User inviter = userRepository.findByIdAndOrganizationId(currentUserId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        String rawToken = TokenHashUtil.generateOpaqueToken();
        TeamInvitation invitation = TeamInvitation.builder()
                .organization(organization)
                .email(normalizedEmail)
                .role(request.role())
                .tokenHash(TokenHashUtil.sha256Hex(rawToken))
                .status(InvitationStatus.PENDING)
                .invitedBy(inviter)
                .expiresAt(Instant.now().plusMillis(invitationExpirationMs))
                .build();

        TeamInvitation saved = teamInvitationRepository.save(invitation);
        auditLogService.recordCurrentActorEvent(
                AuditAction.TEAM_MEMBER_INVITED,
                AuditEntityType.TEAM_INVITATION,
                saved.getId(),
                "Invited '" + saved.getEmail() + "' with role " + saved.getRole()
        );
        notificationService.notifyTeamInvitationCreated(
                organizationId,
                organization.getName(),
                saved.getId(),
                saved.getEmail(),
                saved.getRole(),
                inviter.getFullName(),
                rawToken,
                currentUserId
        );
        log.info("Created team invitationId={} role={} organizationId={}", saved.getId(), saved.getRole(), organizationId);
        return exposeInviteTokenInResponse
                ? TeamInvitationResponse.from(saved, rawToken)
                : TeamInvitationResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public PagedResponse<TeamInvitationResponse> getInvitations(InvitationStatus status, Pageable pageable) {
        SortValidationUtil.validateSort(pageable, ALLOWED_INVITATION_SORT_FIELDS);
        Long organizationId = TenantContext.getCurrentOrganizationId();

        Page<TeamInvitation> page = teamInvitationRepository.findAllByOrganizationIdWithStatus(
                organizationId,
                status,
                pageable
        );
        return PagedResponse.from(page.map(TeamInvitationResponse::from));
    }

    @Transactional
    public void revokeInvitation(Long invitationId) {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        TeamInvitation invitation = teamInvitationRepository.findByIdAndOrganizationId(invitationId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Invitation not found"));

        if (invitation.getStatus() != InvitationStatus.PENDING) {
            throw new BadRequestException("Only pending invitations can be revoked");
        }

        invitation.setStatus(InvitationStatus.REVOKED);
        teamInvitationRepository.save(invitation);
        auditLogService.recordCurrentActorEvent(
                AuditAction.TEAM_INVITATION_REVOKED,
                AuditEntityType.TEAM_INVITATION,
                invitationId,
                "Revoked invitation for '" + invitation.getEmail() + "'"
        );
        log.info("Revoked invitationId={} organizationId={}", invitationId, organizationId);
    }

    @Transactional
    public AuthResponse acceptInvitation(AcceptInvitationRequest request) {
        String tokenHash = TokenHashUtil.sha256Hex(request.token().trim());
        TeamInvitation invitation = teamInvitationRepository.findByTokenHashWithOrganization(tokenHash)
                .orElseThrow(() -> new InvalidTokenException("Invalid or expired invitation token"));

        if (invitation.getStatus() != InvitationStatus.PENDING) {
            throw new InvalidTokenException("Invitation has already been used or revoked");
        }
        if (invitation.getExpiresAt().isBefore(Instant.now())) {
            invitation.setStatus(InvitationStatus.EXPIRED);
            teamInvitationRepository.save(invitation);
            throw new InvalidTokenException("Invitation token has expired");
        }

        Organization organization = invitation.getOrganization();
        if (!organization.isActive()) {
            throw new BadRequestException("Organization is inactive");
        }

        if (userRepository.existsByEmailIgnoreCase(invitation.getEmail())) {
            throw new DuplicateResourceException("An account with this email already exists");
        }

        int maxSeats = PlanLimitPolicy.getMaxSeats(organization.getPlan());
        long activeSeats = userRepository.countByOrganizationIdAndActiveTrue(organization.getId());
        if (activeSeats >= maxSeats) {
            throw new PlanLimitExceededException(
                    "Seat limit reached for " + organization.getPlan() + " plan (max " + maxSeats + " seats)"
            );
        }

        User newUser = User.builder()
                .organization(organization)
                .fullName(request.fullName().trim())
                .email(invitation.getEmail())
                .passwordHash(passwordEncoder.encode(request.password()))
                .role(invitation.getRole())
                .active(true)
                .build();
        User savedUser = userRepository.save(newUser);

        invitation.setStatus(InvitationStatus.ACCEPTED);
        invitation.setAcceptedAt(Instant.now());
        teamInvitationRepository.save(invitation);

        auditLogService.recordEvent(
                organization.getId(),
                savedUser.getId(),
                savedUser.getEmail(),
                AuditAction.TEAM_INVITATION_ACCEPTED,
                AuditEntityType.TEAM_INVITATION,
                invitation.getId(),
                "Accepted invitation for '" + savedUser.getEmail() + "' as " + savedUser.getRole()
        );
        notificationService.notifyTeamInvitationAccepted(
                organization.getId(),
                organization.getName(),
                invitation.getId(),
                savedUser.getId(),
                savedUser.getEmail(),
                savedUser.getFullName(),
                savedUser.getRole(),
                invitation.getInvitedBy() != null ? invitation.getInvitedBy().getId() : null
        );
        log.info("Accepted invitationId={} created userId={} organizationId={}",
                invitation.getId(), savedUser.getId(), organization.getId());
        return authService.issueTokenPairForUser(savedUser, organization);
    }

    @Transactional
    public UserResponse updateMemberRole(Long memberId, UpdateMemberRoleRequest request) {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Long currentUserId = TenantContext.getCurrentUserId();
        Role actorRole = TenantContext.getCurrentRole();

        if (memberId.equals(currentUserId)) {
            throw new BadRequestException("Cannot change your own role");
        }

        User member = userRepository.findByIdAndOrganizationId(memberId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Team member not found"));

        validateManageableTargetMember(actorRole, member.getRole());
        validateTargetRoleAssignment(actorRole, request.role());

        Role previousRole = member.getRole();
        member.setRole(request.role());
        User saved = userRepository.save(member);
        auditLogService.recordCurrentActorEvent(
                AuditAction.TEAM_MEMBER_ROLE_UPDATED,
                AuditEntityType.USER,
                saved.getId(),
                "Changed role for '" + saved.getEmail() + "' from " + previousRole + " to " + saved.getRole()
        );
        log.info("Updated role for memberId={} to {} organizationId={}", memberId, request.role(), organizationId);
        return UserResponse.from(saved);
    }

    @Transactional
    public UserResponse updateMemberStatus(Long memberId, UpdateMemberStatusRequest request) {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Long currentUserId = TenantContext.getCurrentUserId();
        Role actorRole = TenantContext.getCurrentRole();

        if (memberId.equals(currentUserId)) {
            throw new BadRequestException("Cannot change your own active status");
        }

        User member = userRepository.findByIdAndOrganizationId(memberId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Team member not found"));

        validateManageableTargetMember(actorRole, member.getRole());

        boolean targetActive = Boolean.TRUE.equals(request.active());
        if (targetActive && !member.isActive()) {
            int maxSeats = PlanLimitPolicy.getMaxSeats(member.getOrganization().getPlan());
            long activeSeats = userRepository.countByOrganizationIdAndActiveTrue(organizationId);
            if (activeSeats >= maxSeats) {
                throw new PlanLimitExceededException(
                        "Seat limit reached for " + member.getOrganization().getPlan() + " plan (max " + maxSeats + " seats)"
                );
            }
        }

        member.setActive(targetActive);
        User saved = userRepository.save(member);

        if (!targetActive) {
            refreshTokenRepository.revokeAllActiveByUserIdAndOrganizationId(member.getId(), organizationId);
        }

        auditLogService.recordCurrentActorEvent(
                targetActive ? AuditAction.TEAM_MEMBER_STATUS_UPDATED : AuditAction.TEAM_MEMBER_DEACTIVATED,
                AuditEntityType.USER,
                saved.getId(),
                (targetActive ? "Activated" : "Deactivated") + " member '" + saved.getEmail() + "'"
        );
        log.info("Updated active={} for memberId={} organizationId={}", targetActive, memberId, organizationId);
        return UserResponse.from(saved);
    }

    @Transactional
    public void deactivateMember(Long memberId) {
        updateMemberStatus(memberId, new UpdateMemberStatusRequest(false));
    }

    private void validateTargetRoleAssignment(Role actorRole, Role targetRole) {
        if (targetRole == Role.OWNER) {
            throw new ForbiddenException("Cannot assign the OWNER role");
        }
        if (actorRole == Role.ADMIN && targetRole == Role.ADMIN) {
            throw new ForbiddenException("Only the workspace OWNER can assign the ADMIN role");
        }
    }

    private void validateManageableTargetMember(Role actorRole, Role currentTargetRole) {
        if (currentTargetRole == Role.OWNER) {
            throw new ForbiddenException("Cannot modify the workspace OWNER");
        }
        if (actorRole == Role.ADMIN && currentTargetRole == Role.ADMIN) {
            throw new ForbiddenException("Only the workspace OWNER can manage ADMIN users");
        }
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
