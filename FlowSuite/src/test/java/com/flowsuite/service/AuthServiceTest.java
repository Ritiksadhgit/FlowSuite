package com.flowsuite.service;

import com.flowsuite.config.JwtProperties;
import com.flowsuite.config.StripeProperties;
import com.flowsuite.dto.AuthResponse;
import com.flowsuite.dto.ForgotPasswordRequest;
import com.flowsuite.dto.LoginRequest;
import com.flowsuite.dto.MessageResponse;
import com.flowsuite.dto.RefreshTokenRequest;
import com.flowsuite.dto.RegisterRequest;
import com.flowsuite.dto.ResetPasswordRequest;
import com.flowsuite.entity.Organization;
import com.flowsuite.entity.PasswordResetToken;
import com.flowsuite.entity.RefreshToken;
import com.flowsuite.entity.User;
import com.flowsuite.enums.Role;
import com.flowsuite.enums.SubscriptionPlan;
import com.flowsuite.exception.DuplicateResourceException;
import com.flowsuite.exception.InvalidTokenException;
import com.flowsuite.exception.UnauthorizedException;
import com.flowsuite.repository.PasswordResetTokenRepository;
import com.flowsuite.repository.RefreshTokenRepository;
import com.flowsuite.repository.SubscriptionRepository;
import com.flowsuite.repository.UserRepository;
import com.flowsuite.security.JwtService;
import com.flowsuite.security.UserPrincipal;
import com.flowsuite.util.TokenHashUtil;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private RefreshTokenRepository refreshTokenRepository;
    @Mock
    private PasswordResetTokenRepository passwordResetTokenRepository;
    @Mock
    private OrganizationService organizationService;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private AuthenticationManager authenticationManager;
    @Mock
    private JwtService jwtService;
    @Mock
    private JwtProperties jwtProperties;
    @Mock
    private SubscriptionRepository subscriptionRepository;
    @Mock
    private StripeProperties stripeProperties;
    @Mock
    private AuditLogService auditLogService;
    @Mock
    private NotificationService notificationService;

    @InjectMocks
    private AuthService authService;

    private Organization organization;
    private User ownerUser;

    @BeforeEach
    void setUp() {
        organization = Organization.builder()
                .id(1L)
                .name("Acme Corp")
                .slug("acme-corp")
                .plan(SubscriptionPlan.FREE)
                .active(true)
                .build();

        ownerUser = User.builder()
                .id(10L)
                .organization(organization)
                .fullName("Ritik Sadh")
                .email("ritik@acme.com")
                .passwordHash("bcrypt-hash")
                .role(Role.OWNER)
                .active(true)
                .build();
    }

    @Test
    void registerCreatesOrganizationAndOwnerAndIssuesTokens() {
        RegisterRequest request = new RegisterRequest("Ritik Sadh", "Ritik@Acme.com", "Password123!", "Acme Corp");

        when(userRepository.existsByEmailIgnoreCase("ritik@acme.com")).thenReturn(false);
        when(organizationService.createOrganization("Acme Corp")).thenReturn(organization);
        when(passwordEncoder.encode("Password123!")).thenReturn("bcrypt-hash");
        when(userRepository.save(any(User.class))).thenReturn(ownerUser);
        when(jwtService.generateAccessToken(any(UserPrincipal.class))).thenReturn("access-jwt");
        when(jwtService.generateRefreshToken(any(UserPrincipal.class))).thenReturn("refresh-jwt");
        when(jwtService.getRefreshTokenExpiry()).thenReturn(Instant.now().plusSeconds(3600));
        when(jwtService.getAccessExpirationSeconds()).thenReturn(900L);

        AuthResponse response = authService.register(request);

        assertThat(response.accessToken()).isEqualTo("access-jwt");
        assertThat(response.refreshToken()).isEqualTo("refresh-jwt");
        assertThat(response.user().role()).isEqualTo(Role.OWNER);
        assertThat(response.user().organizationId()).isEqualTo(1L);
        assertThat(response.organization().name()).isEqualTo("Acme Corp");
        verify(refreshTokenRepository).save(any(RefreshToken.class));
    }

    @Test
    void registerThrowsDuplicateResourceWhenEmailExists() {
        RegisterRequest request = new RegisterRequest("Ritik", "ritik@acme.com", "Password123!", "Acme Corp");
        when(userRepository.existsByEmailIgnoreCase("ritik@acme.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(DuplicateResourceException.class);
        verify(organizationService, never()).createOrganization(anyString());
    }

    @Test
    void loginAuthenticatesAndReturnsTokens() {
        LoginRequest request = new LoginRequest("ritik@acme.com", "Password123!");
        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenReturn(new UsernamePasswordAuthenticationToken("ritik@acme.com", null));
        when(userRepository.findByEmailWithOrganization("ritik@acme.com")).thenReturn(Optional.of(ownerUser));
        when(jwtService.generateAccessToken(any(UserPrincipal.class))).thenReturn("access-jwt");
        when(jwtService.generateRefreshToken(any(UserPrincipal.class))).thenReturn("refresh-jwt");
        when(jwtService.getRefreshTokenExpiry()).thenReturn(Instant.now().plusSeconds(3600));
        when(jwtService.getAccessExpirationSeconds()).thenReturn(900L);

        AuthResponse response = authService.login(request);

        assertThat(response.accessToken()).isEqualTo("access-jwt");
        assertThat(response.user().email()).isEqualTo("ritik@acme.com");
    }

    @Test
    void loginRejectsInactiveOrganization() {
        organization.setActive(false);
        LoginRequest request = new LoginRequest("ritik@acme.com", "Password123!");
        when(userRepository.findByEmailWithOrganization("ritik@acme.com")).thenReturn(Optional.of(ownerUser));

        assertThatThrownBy(() -> authService.login(request))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void refreshTokenRotatesOldTokenAndIssuesNewPair() {
        String oldRefresh = "old-refresh-token";
        Claims claims = mock(Claims.class);
        when(claims.get(JwtService.CLAIM_ORG_ID, Long.class)).thenReturn(1L);
        when(jwtService.parseAndValidateRefreshToken(oldRefresh)).thenReturn(claims);

        RefreshToken stored = RefreshToken.builder()
                .id(5L)
                .organization(organization)
                .user(ownerUser)
                .tokenHash(TokenHashUtil.sha256Hex(oldRefresh))
                .expiresAt(Instant.now().plusSeconds(600))
                .revoked(false)
                .build();

        when(refreshTokenRepository.findByTokenHashWithUserAndOrg(TokenHashUtil.sha256Hex(oldRefresh)))
                .thenReturn(Optional.of(stored));
        when(jwtService.generateAccessToken(any(UserPrincipal.class))).thenReturn("new-access");
        when(jwtService.generateRefreshToken(any(UserPrincipal.class))).thenReturn("new-refresh");
        when(jwtService.getRefreshTokenExpiry()).thenReturn(Instant.now().plusSeconds(3600));
        when(jwtService.getAccessExpirationSeconds()).thenReturn(900L);

        AuthResponse response = authService.refreshToken(new RefreshTokenRequest(oldRefresh));

        assertThat(stored.isRevoked()).isTrue();
        assertThat(response.accessToken()).isEqualTo("new-access");
        assertThat(response.refreshToken()).isEqualTo("new-refresh");
    }

    @Test
    void refreshTokenRejectsRevokedToken() {
        String oldRefresh = "revoked-refresh-token";
        Claims claims = mock(Claims.class);
        when(claims.get(JwtService.CLAIM_ORG_ID, Long.class)).thenReturn(1L);
        when(jwtService.parseAndValidateRefreshToken(oldRefresh)).thenReturn(claims);

        RefreshToken stored = RefreshToken.builder()
                .id(5L)
                .organization(organization)
                .user(ownerUser)
                .tokenHash(TokenHashUtil.sha256Hex(oldRefresh))
                .expiresAt(Instant.now().plusSeconds(600))
                .revoked(true)
                .build();

        when(refreshTokenRepository.findByTokenHashWithUserAndOrg(TokenHashUtil.sha256Hex(oldRefresh)))
                .thenReturn(Optional.of(stored));

        assertThatThrownBy(() -> authService.refreshToken(new RefreshTokenRequest(oldRefresh)))
                .isInstanceOf(InvalidTokenException.class);
    }

    @Test
    void forgotPasswordDoesNotExposeTokenWhenDisabled() {
        ReflectionTestUtils.setField(authService, "exposeResetTokenInResponse", false);
        when(userRepository.findByEmailWithOrganization("ritik@acme.com")).thenReturn(Optional.of(ownerUser));
        when(jwtProperties.getPasswordResetExpirationMs()).thenReturn(900_000L);

        MessageResponse response = authService.forgotPassword(new ForgotPasswordRequest("ritik@acme.com"));

        assertThat(response.resetToken()).isNull();
        verify(passwordResetTokenRepository).save(any(PasswordResetToken.class));
    }

    @Test
    void resetPasswordRejectsExpiredToken() {
        String rawToken = "expired-reset-token";
        PasswordResetToken resetToken = PasswordResetToken.builder()
                .id(1L)
                .organization(organization)
                .user(ownerUser)
                .tokenHash(TokenHashUtil.sha256Hex(rawToken))
                .expiresAt(Instant.now().minusSeconds(10))
                .used(false)
                .build();

        when(passwordResetTokenRepository.findByTokenHashWithUserAndOrg(TokenHashUtil.sha256Hex(rawToken)))
                .thenReturn(Optional.of(resetToken));

        assertThatThrownBy(() -> authService.resetPassword(new ResetPasswordRequest(rawToken, "NewPass123!")))
                .isInstanceOf(InvalidTokenException.class);
    }
}
