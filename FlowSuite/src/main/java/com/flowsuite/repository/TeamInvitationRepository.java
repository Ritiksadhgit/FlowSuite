package com.flowsuite.repository;

import com.flowsuite.entity.TeamInvitation;
import com.flowsuite.enums.InvitationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface TeamInvitationRepository extends JpaRepository<TeamInvitation, Long> {

    @Query("""
            SELECT ti FROM TeamInvitation ti
            JOIN FETCH ti.organization
            JOIN FETCH ti.invitedBy
            WHERE ti.id = :id AND ti.organization.id = :organizationId
            """)
    Optional<TeamInvitation> findByIdAndOrganizationId(@Param("id") Long id, @Param("organizationId") Long organizationId);

    @Query("""
            SELECT ti FROM TeamInvitation ti
            JOIN FETCH ti.organization
            JOIN FETCH ti.invitedBy
            WHERE ti.tokenHash = :tokenHash
            """)
    Optional<TeamInvitation> findByTokenHashWithOrganization(@Param("tokenHash") String tokenHash);

    @EntityGraph(attributePaths = {"organization", "invitedBy"})
    @Query("""
            SELECT ti FROM TeamInvitation ti
            WHERE ti.organization.id = :organizationId
              AND (:status IS NULL OR ti.status = :status)
            """)
    Page<TeamInvitation> findAllByOrganizationIdWithStatus(
            @Param("organizationId") Long organizationId,
            @Param("status") InvitationStatus status,
            Pageable pageable
    );

    boolean existsByOrganizationIdAndEmailIgnoreCaseAndStatus(
            Long organizationId,
            String email,
            InvitationStatus status
    );

    long countByOrganizationIdAndStatus(Long organizationId, InvitationStatus status);
}
