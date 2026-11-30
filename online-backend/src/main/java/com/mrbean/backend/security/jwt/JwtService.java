package com.mrbean.backend.security.jwt;

import com.mrbean.backend.auth.entity.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

/**
 * HS256 login tokens for the app's server calls (rescuer views, grant download). Automatic upload does not use
 * them: uploads are authenticated by each record's own signature, so an expired token never blocks delivery.
 */
@Service
public class JwtService {

    public record IssuedToken(String value, Instant expiresAt) {
    }

    private final SecretKey signingKey;
    private final long expiration;

    public JwtService(
            @Value("${jwt.secret:}") String secret,
            @Value("${jwt.expiration}") long expiration) {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("JWT_SECRET must be set to at least 32 characters (environment variable JWT_SECRET).");
        }
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expiration = expiration;
    }

    public IssuedToken generateToken(User user) {
        Instant now = Instant.now();
        Instant expiresAt = now.plusMillis(expiration);
        String token = Jwts.builder()
                .subject(user.getId())
                .claim("role", user.getRole().name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .signWith(signingKey)
                .compact();
        return new IssuedToken(token, expiresAt);
    }

    /** Verifies signature and expiry; throws JwtException when either fails. */
    public Claims extractClaims(String token) {
        return Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}
