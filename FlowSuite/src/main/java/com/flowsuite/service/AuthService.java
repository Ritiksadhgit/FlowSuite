package com.flowsuite.service;

import com.flowsuite.config.JwtProperties;
import com.flowsuite.config.StripeProperties;
import com.flowsuite.dto.AuthResponse;
import com.flowsuite.dto.ForgotPasswordRequest;
import com.flowsuite.dto.LoginRequest;
import com.flowsuite.dto.LogoutRequest;
import com.flowsuite.dto.MessageResponse;
import com.flowsuite.dto.OrganizationResponse;
import com.flowsuite.dto.RefreshTokenRequest;
import com.flowsuite.dto.RegisterRequest;
import com.flowsuite.dto.ResetPasswordRequest;
import com.flowsuite.dto.UserProfileResponse;
import com.flowsuite.dto.UserResponse;
import com.flowsuite.entity.Organization;
import com.flowsuite.entity.PasswordResetToken;
import com.flowsuite.entity.RefreshToken;
import com.flowsuite.entity.Subscription;
import com.flowsuite.entity.User;
import com.flowsuite.enums.AuditAction;
import com.flowsuite.enums.AuditEntityType;
import com.flowsuite.enums.Role;
import com.flowsuite.enums.SubscriptionPlan;
import com.flowsuite.enums.SubscriptionStatus;
import com.flowsuite.exception.DuplicateResourceException;
import com.flowsuite.exception.ForbiddenException;
import com.flowsuite.exception.InvalidTokenException;
import com.flowsuite.exception.ResourceNotFoundException;
import com.flowsuite.exception.UnauthorizedException;
import com.flowsuite.repository.PasswordResetTokenRepository;
import com.flowsuite.repository.RefreshTokenRepository;
import com.flowsuite.repository.SubscriptionRepository;
import com.flowsuite.repository.UserRepository;
import com.flowsuite.security.JwtService;
import com.flowsuite.security.TenantContext;
import com.flowsuite.security.UserPrincipal;
import com.flowsuite.util.TokenHashUtil;
import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.Locale;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private static final String GENERIC_FORGOT_PASSWORD_MESSAGE =
            "If an account with that email exists, password reset instructions have been generated.";

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final OrganizationService organizationService;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final JwtProperties jwtProperties;
    private final SubscriptionRepository subscriptionRepository;
    private final StripeProperties stripeProperties;
    private final AuditLogService auditLogService;
    private final NotificationService notificationService;

    @Value("${app.auth.expose-reset-token-in-response:false}")
    private boolean exposeResetTokenInResponse;

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String normalizedEmail = normalizeEmail(request.email());
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new DuplicateResourceException("An account with this email already exists");
        }

        Organization organization = organizationService.createOrganization(request.organizationName());

        User user = User.builder()
                .organization(organization)
                .fullName(request.fullName().trim())
                .email(normalizedEmail)
                .passwordHash(passwordEncoder.encode(request.password()))
                .role(Role.OWNER)
                .active(true)
                .build();
        User savedUser = userRepository.save(user);

        String currency = stripeProperties != null && StringUtils.hasText(stripeProperties.getCurrency())
                ? stripeProperties.getCurrency().trim().toUpperCase(Locale.ROOT)
                : "INR";
        subscriptionRepository.save(Subscription.builder()
                .organization(organization)
                .plan(SubscriptionPlan.FREE)
                .status(SubscriptionStatus.ACTIVE)
                .amountMinorUnits(0L)
                .currency(currency)
                .currentPeriodStart(Instant.now())
                .build());

        auditLogService.recordEvent(
                organization.getId(),
                savedUser.getId(),
                savedUser.getEmail(),
                AuditAction.ORGANIZATION_CREATED,
                AuditEntityType.ORGANIZATION,
                organization.getId(),
                "Created organization '" + organization.getName() + "'"
        );
        auditLogService.recordEvent(
                organization.getId(),
                savedUser.getId(),
                savedUser.getEmail(),
                AuditAction.USER_REGISTERED,
                AuditEntityType.USER,
                savedUser.getId(),
                "Registered owner user '" + savedUser.getEmail() + "'"
        );
        notificationService.notifyWelcomeOnRegistration(
                organization.getId(),
                savedUser.getId(),
                savedUser.getEmail(),
                savedUser.getFullName(),
                organization.getName()
        );

        log.info("Registered new userId={} and organizationId={}", savedUser.getId(), organization.getId());
        return issueTokenPair(savedUser, organization);
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        String normalizedEmail = normalizeEmail(request.email());
        try {
            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(normalizedEmail, request.password())
            );
        } catch (AuthenticationException ex) {
            userRepository.findByEmailWithOrganization(normalizedEmail).ifPresent(existing ->
                    auditLogService.recordEvent(
                            existing.getOrganization().getId(),
                            existing.getId(),
                            existing.getEmail(),
                            AuditAction.USER_LOGIN_FAILED,
                            AuditEntityType.USER,
                            existing.getId(),
                            "Failed login attempt for '" + existing.getEmail() + "'"
                    )
            );
            throw ex;
        }

        User user = userRepository.findByEmailWithOrganization(normalizedEmail)
                .orElseThrow(() -> new UnauthorizedException("Invalid credentials"));

        Organization organization = user.getOrganization();
        if (!user.isActive() || !organization.isActive()) {
            auditLogService.recordEvent(
                    organization.getId(),
                    user.getId(),
                    user.getEmail(),
                    AuditAction.USER_LOGIN_FAILED,
                    AuditEntityType.USER,
                    user.getId(),
                    "Blocked login for inactive user or organization"
            );
            throw new UnauthorizedException("Account or organization is inactive");
        }

        auditLogService.recordEvent(
                organization.getId(),
                user.getId(),
                user.getEmail(),
                AuditAction.USER_LOGIN_SUCCESS,
                AuditEntityType.USER,
                user.getId(),
                "User logged in"
        );
        log.info("User logged in userId={} organizationId={}", user.getId(), organization.getId());
        return issueTokenPair(user, organization);
    }

    @Transactional
    public AuthResponse refreshToken(RefreshTokenRequest request) {
        Claims claims = jwtService.parseAndValidateRefreshToken(request.refreshToken());
        Long tokenOrgId = claims.get(JwtService.CLAIM_ORG_ID, Long.class);

        String tokenHash = TokenHashUtil.sha256Hex(request.refreshToken());
        RefreshToken storedToken = refreshTokenRepository.findByTokenHashWithUserAndOrg(tokenHash)
                .orElseThrow(() -> new InvalidTokenException("Refresh token is invalid"));

        if (storedToken.isRevoked() || storedToken.getExpiresAt().isBefore(Instant.now())) {
            throw new InvalidTokenException("Refresh token is revoked or expired");
        }

        User user = storedToken.getUser();
        Organization organization = storedToken.getOrganization();
        if (!user.isActive() || !organization.isActive()
                || tokenOrgId == null
                || !tokenOrgId.equals(organization.getId())) {
            throw new InvalidTokenException("Refresh token is no longer valid");
        }

        storedToken.setRevoked(true);
        refreshTokenRepository.save(storedToken);

        return issueTokenPair(user, organization);
    }

    @Transactional
    public MessageResponse logout(LogoutRequest request) {
        UserPrincipal principal = TenantContext.getCurrentPrincipal();
        if (request != null && StringUtils.hasText(request.refreshToken())) {
            String tokenHash = TokenHashUtil.sha256Hex(request.refreshToken());
            refreshTokenRepository.findByTokenHashWithUserAndOrg(tokenHash).ifPresent(token -> {
                if (!token.getUser().getId().equals(principal.getUserId())
                        || !token.getOrganization().getId().equals(principal.getOrganizationId())) {
                    throw new ForbiddenException("Cannot revoke a token belonging to another user");
                }
                token.setRevoked(true);
                refreshTokenRepository.save(token);
            });
        } else {
            refreshTokenRepository.revokeAllActiveByUserIdAndOrganizationId(
                    principal.getUserId(),
                    principal.getOrganizationId()
            );
        }
        auditLogService.recordEvent(
                principal.getOrganizationId(),
                principal.getUserId(),
                principal.getEmail(),
                AuditAction.USER_LOGOUT,
                AuditEntityType.USER,
                principal.getUserId(),
                "User logged out"
        );
        log.info("User logged out userId={} organizationId={}", principal.getUserId(), principal.getOrganizationId());
        return new MessageResponse("Logged out successfully");
    }

    @Transactional
    public MessageResponse forgotPassword(ForgotPasswordRequest request) {
        String normalizedEmail = normalizeEmail(request.email());
        return userRepository.findByEmailWithOrganization(normalizedEmail)
                .filter(user -> user.isActive() && user.getOrganization().isActive())
                .map(user -> {
                    passwordResetTokenRepository.invalidateAllActiveByUserIdAndOrganizationId(
                            user.getId(),
                            user.getOrganization().getId()
                    );

                    String rawToken = TokenHashUtil.generateOpaqueToken();
                    PasswordResetToken resetToken = PasswordResetToken.builder()
                            .organization(user.getOrganization())
                            .user(user)
                            .tokenHash(TokenHashUtil.sha256Hex(rawToken))
                            .expiresAt(Instant.now().plusMillis(jwtProperties.getPasswordResetExpirationMs()))
                            .used(false)
                            .build();
                    passwordResetTokenRepository.save(resetToken);

                    auditLogService.recordEvent(
                            user.getOrganization().getId(),
                            user.getId(),
                            user.getEmail(),
                            AuditAction.PASSWORD_RESET_REQUESTED,
                            AuditEntityType.USER,
                            user.getId(),
                            "Password reset requested"
                    );
                    notificationService.notifyPasswordResetRequested(
                            user.getOrganization().getId(),
                            user.getId(),
                            user.getEmail(),
                            user.getFullName(),
                            rawToken
                    );
                    log.info("Generated password reset token for userId={} organizationId={}",
                            user.getId(), user.getOrganization().getId());

                    return exposeResetTokenInResponse
                            ? new MessageResponse(GENERIC_FORGOT_PASSWORD_MESSAGE, rawToken)
                            : new MessageResponse(GENERIC_FORGOT_PASSWORD_MESSAGE);
                })
                .orElseGet(() -> new MessageResponse(GENERIC_FORGOT_PASSWORD_MESSAGE));
    }

    @Transactional
    public MessageResponse resetPassword(ResetPasswordRequest request) {
        String tokenHash = TokenHashUtil.sha256Hex(request.token());
        PasswordResetToken resetToken = passwordResetTokenRepository.findByTokenHashWithUserAndOrg(tokenHash)
                .orElseThrow(() -> new InvalidTokenException("Invalid or expired password reset token"));

        if (resetToken.isUsed() || resetToken.getExpiresAt().isBefore(Instant.now())) {
            throw new InvalidTokenException("Invalid or expired password reset token");
        }

        User user = resetToken.getUser();
        Organization organization = resetToken.getOrganization();
        if (!user.isActive() || !organization.isActive()) {
            throw new InvalidTokenException("Account is inactive");
        }

        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        userRepository.save(user);

        resetToken.setUsed(true);
        passwordResetTokenRepository.save(resetToken);

        refreshTokenRepository.revokeAllActiveByUserIdAndOrganizationId(user.getId(), organization.getId());
        auditLogService.recordEvent(
                organization.getId(),
                user.getId(),
                user.getEmail(),
                AuditAction.PASSWORD_RESET_COMPLETED,
                AuditEntityType.USER,
                user.getId(),
                "Password reset completed"
        );
        log.info("Password reset completed for userId={} organizationId={}", user.getId(), organization.getId());

        return new MessageResponse("Password has been reset successfully");
    }

    @Transactional(readOnly = true)
    public UserProfileResponse getCurrentUserProfile() {
        UserPrincipal principal = TenantContext.getCurrentPrincipal();
        User user = userRepository.findByIdAndOrganizationId(principal.getUserId(), principal.getOrganizationId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        return new UserProfileResponse(
                UserResponse.from(user),
                OrganizationResponse.from(user.getOrganization())
        );
    }

    @Transactional
    public AuthResponse issueTokenPairForUser(User user, Organization organization) {
        return issueTokenPair(user, organization);
    }

    private AuthResponse issueTokenPair(User user, Organization organization) {
        UserPrincipal principal = UserPrincipal.from(user);
        String accessToken = jwtService.generateAccessToken(principal);
        String refreshToken = jwtService.generateRefreshToken(principal);

        RefreshToken refreshEntity = RefreshToken.builder()
                .organization(organization)
                .user(user)
                .tokenHash(TokenHashUtil.sha256Hex(refreshToken))
                .expiresAt(jwtService.getRefreshTokenExpiry())
                .revoked(false)
                .build();
        refreshTokenRepository.save(refreshEntity);

        return new AuthResponse(
                accessToken,
                refreshToken,
                "Bearer",
                jwtService.getAccessExpirationSeconds(),
                UserResponse.from(user),
                OrganizationResponse.from(organization)
        );
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
