package com.flowsuite.security;

import com.flowsuite.config.JwtProperties;
import com.flowsuite.enums.Role;
import com.flowsuite.exception.InvalidTokenException;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private JwtService jwtService;
    private UserPrincipal principal;

    @BeforeEach
    void setUp() {
        JwtProperties properties = new JwtProperties();
        properties.setSecret("UnitTestJwtSecretKeyThatIsAtLeast32BytesLongForHS256!");
        properties.setAccessExpirationMs(60_000L);
        properties.setRefreshExpirationMs(120_000L);

        jwtService = new JwtService(properties);
        jwtService.init();

        principal = new UserPrincipal(
                10L,
                25L,
                "owner@acme.com",
                "hashed",
                Role.OWNER,
                true
        );
    }

    @Test
    void generateAndValidateAccessTokenSuccess() {
        String token = jwtService.generateAccessToken(principal);
        Claims claims = jwtService.parseAndValidateAccessToken(token);

        assertThat(claims.getSubject()).isEqualTo("owner@acme.com");
        assertThat(claims.get(JwtService.CLAIM_USER_ID, Long.class)).isEqualTo(10L);
        assertThat(claims.get(JwtService.CLAIM_ORG_ID, Long.class)).isEqualTo(25L);
        assertThat(claims.get(JwtService.CLAIM_ROLE, String.class)).isEqualTo("OWNER");
        assertThat(claims.get(JwtService.CLAIM_TOKEN_TYPE, String.class)).isEqualTo(JwtService.TOKEN_TYPE_ACCESS);
    }

    @Test
    void rejectsRefreshTokenWhenValidatingAsAccessToken() {
        String refreshToken = jwtService.generateRefreshToken(principal);

        assertThatThrownBy(() -> jwtService.parseAndValidateAccessToken(refreshToken))
                .isInstanceOf(InvalidTokenException.class);
    }

    @Test
    void rejectsAccessTokenWhenValidatingAsRefreshToken() {
        String accessToken = jwtService.generateAccessToken(principal);

        assertThatThrownBy(() -> jwtService.parseAndValidateRefreshToken(accessToken))
                .isInstanceOf(InvalidTokenException.class);
    }

    @Test
    void rejectsMalformedOrTamperedToken() {
        String token = jwtService.generateAccessToken(principal) + "tampered";

        assertThatThrownBy(() -> jwtService.parseAndValidateAccessToken(token))
                .isInstanceOf(InvalidTokenException.class);
    }

    @Test
    void rejectsExpiredToken() {
        JwtProperties expiredProps = new JwtProperties();
        expiredProps.setSecret("UnitTestJwtSecretKeyThatIsAtLeast32BytesLongForHS256!");
        expiredProps.setAccessExpirationMs(-1000L);
        JwtService expiredJwtService = new JwtService(expiredProps);
        expiredJwtService.init();

        String expiredToken = expiredJwtService.generateAccessToken(principal);

        assertThatThrownBy(() -> expiredJwtService.parseAndValidateAccessToken(expiredToken))
                .isInstanceOf(InvalidTokenException.class);
    }

    @Test
    void rejectsShortJwtSecretOnInit() {
        JwtProperties weakProps = new JwtProperties();
        weakProps.setSecret("too-short");
        JwtService weakService = new JwtService(weakProps);

        assertThatThrownBy(weakService::init)
                .isInstanceOf(IllegalStateException.class);
    }
}
