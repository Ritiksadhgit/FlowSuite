package com.flowsuite.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.flowsuite.entity.TeamInvitation;
import com.flowsuite.enums.InvitationStatus;
import com.flowsuite.enums.Role;

import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record TeamInvitationResponse(
        Long id,
        Long organizationId,
        String email,
        Role role,
        InvitationStatus status,
        Long invitedById,
        String invitedByName,
        Instant expiresAt,
        Instant acceptedAt,
        Instant createdAt,
        String inviteToken
) {
    public static TeamInvitationResponse from(TeamInvitation invitation, String rawToken) {
        return new TeamInvitationResponse(
                invitation.getId(),
                invitation.getOrganization().getId(),
                invitation.getEmail(),
                invitation.getRole(),
                invitation.getStatus(),
                invitation.getInvitedBy().getId(),
                invitation.getInvitedBy().getFullName(),
                invitation.getExpiresAt(),
                invitation.getAcceptedAt(),
                invitation.getCreatedAt(),
                rawToken
        );
    }

    public static TeamInvitationResponse from(TeamInvitation invitation) {
        return from(invitation, null);
    }
}
