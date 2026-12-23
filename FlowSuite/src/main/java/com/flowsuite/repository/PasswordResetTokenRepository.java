package com.flowsuite.repository;

import com.flowsuite.entity.PasswordResetToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, Long> {

    @Query("SELECT prt FROM PasswordResetToken prt JOIN FETCH prt.user JOIN FETCH prt.organization WHERE prt.tokenHash = :tokenHash")
    Optional<PasswordResetToken> findByTokenHashWithUserAndOrg(@Param("tokenHash") String tokenHash);

    @Modifying
    @Query("UPDATE PasswordResetToken prt SET prt.used = true WHERE prt.user.id = :userId AND prt.organization.id = :organizationId AND prt.used = false")
    int invalidateAllActiveByUserIdAndOrganizationId(@Param("userId") Long userId, @Param("organizationId") Long organizationId);
}
