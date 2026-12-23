package com.flowsuite.controller;

import com.flowsuite.dto.AcceptInvitationRequest;
import com.flowsuite.dto.AuthResponse;
import com.flowsuite.dto.InviteTeamMemberRequest;
import com.flowsuite.dto.PagedResponse;
import com.flowsuite.dto.TeamInvitationResponse;
import com.flowsuite.dto.UpdateMemberRoleRequest;
import com.flowsuite.dto.UpdateMemberStatusRequest;
import com.flowsuite.dto.UserResponse;
import com.flowsuite.enums.InvitationStatus;
import com.flowsuite.enums.Role;
import com.flowsuite.service.TeamService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/team")
@RequiredArgsConstructor
public class TeamController {

    private final TeamService teamService;

    @GetMapping("/members")
    public ResponseEntity<PagedResponse<UserResponse>> getMembers(
            @RequestParam(required = false) Role role,
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false) String search,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.ASC) Pageable pageable
    ) {
        return ResponseEntity.ok(teamService.getMembers(role, active, search, pageable));
    }

    @GetMapping("/members/{memberId}")
    public ResponseEntity<UserResponse> getMember(@PathVariable Long memberId) {
        return ResponseEntity.ok(teamService.getMember(memberId));
    }

    @PatchMapping("/members/{memberId}/role")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<UserResponse> updateMemberRole(
            @PathVariable Long memberId,
            @Valid @RequestBody UpdateMemberRoleRequest request
    ) {
        return ResponseEntity.ok(teamService.updateMemberRole(memberId, request));
    }

    @PatchMapping("/members/{memberId}/status")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<UserResponse> updateMemberStatus(
            @PathVariable Long memberId,
            @Valid @RequestBody UpdateMemberStatusRequest request
    ) {
        return ResponseEntity.ok(teamService.updateMemberStatus(memberId, request));
    }

    @DeleteMapping("/members/{memberId}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<Void> deactivateMember(@PathVariable Long memberId) {
        teamService.deactivateMember(memberId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/invitations")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<TeamInvitationResponse> inviteMember(@Valid @RequestBody InviteTeamMemberRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(teamService.inviteMember(request));
    }

    @GetMapping("/invitations")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'MANAGER')")
    public ResponseEntity<PagedResponse<TeamInvitationResponse>> getInvitations(
            @RequestParam(required = false) InvitationStatus status,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(teamService.getInvitations(status, pageable));
    }

    @DeleteMapping("/invitations/{invitationId}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<Void> revokeInvitation(@PathVariable Long invitationId) {
        teamService.revokeInvitation(invitationId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/invitations/accept")
    public ResponseEntity<AuthResponse> acceptInvitation(@Valid @RequestBody AcceptInvitationRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(teamService.acceptInvitation(request));
    }
}
