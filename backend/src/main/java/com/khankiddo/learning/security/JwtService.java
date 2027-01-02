package com.khankiddo.learning.security;

import com.khankiddo.learning.config.AuthProperties;
import com.khankiddo.learning.model.UserRole;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class JwtService {

    private static final String CLAIM_USERNAME = "username";
    private static final String CLAIM_ROLE = "role";

    private final AuthProperties authProperties;

    public String generateToken(Long userId, String username, String role) {
        Instant now = Instant.now();
        Instant expiry = now.plus(authProperties.getJwtExpirationHours(), ChronoUnit.HOURS);
        return Jwts.builder()
                .subject(String.valueOf(userId))
                .claim(CLAIM_USERNAME, username)
                .claim(CLAIM_ROLE, UserRole.normalize(role))
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .signWith(signingKey())
                .compact();
    }

    public Optional<AuthenticatedUser> parseToken(String token) {
        // Opaque tokens (e.g. kk_ext_*) lack JWT dot separators; skip parsing without exception overhead.
        if (!StringUtils.hasText(token) || token.indexOf('.') < 0) {
            return Optional.empty();
        }
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(signingKey())
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            Long userId = Long.parseLong(claims.getSubject());
            String username = claims.get(CLAIM_USERNAME, String.class);
            String role = UserRole.normalize(claims.get(CLAIM_ROLE, String.class));
            return Optional.of(new AuthenticatedUser(userId, username, role));
        } catch (Exception ignored) {
            return Optional.empty();
        }
    }

    private SecretKey signingKey() {
        byte[] keyBytes = authProperties.getEffectiveJwtSecret().getBytes(StandardCharsets.UTF_8);
        return Keys.hmacShaKeyFor(keyBytes);
    }
}
