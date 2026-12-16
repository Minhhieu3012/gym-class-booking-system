package com.gym.gym_booking.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Objects;

@Service
public class JwtService {

    private final SecretKey signingKey;
    private final long accessExpiration;

    public JwtService(@Value("${jwt.secret}") String secret,
                      @Value("${jwt.access-expiration}") long accessExpiration) {
        byte[] secretBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (secret.isBlank() || secretBytes.length < 32) {
            throw new IllegalArgumentException("GYM_JWT_SECRET must contain at least 32 UTF-8 bytes");
        }
        this.signingKey = Keys.hmacShaKeyFor(secretBytes);
        this.accessExpiration = accessExpiration;
    }

    public String generateAccessToken(UserDetails userDetails) {

        Date now = new Date();

        Date expiry = new Date(
                now.getTime() + accessExpiration
        );

        return Jwts.builder()
                .subject(userDetails.getUsername())
                .claim("type", "access")
                .claim("passwordResetVersion", passwordResetVersion(userDetails))
                .issuedAt(now)
                .expiration(expiry)
                .signWith(signingKey)
                .compact();
    }

    public long getAccessExpirationSeconds() {
        return accessExpiration / 1000L;
    }

    public String extractUsername(String token) {
        return extractAllClaims(token).getSubject();
    }

    public String extractTokenType(String token) {
        return extractAllClaims(token)
                .get("type", String.class);
    }

    public boolean isTokenValid(
            String token,
            UserDetails userDetails
    ) {

        Claims claims = extractAllClaims(token);

        return userDetails.isEnabled()
                && userDetails.isAccountNonLocked()
                && userDetails.isAccountNonExpired()
                && userDetails.isCredentialsNonExpired()
                && userDetails.getUsername().equals(claims.getSubject())
                && "access".equals(claims.get("type", String.class))
                && claims.getExpiration() != null
                && !claims.getExpiration().before(new Date())
                && Objects.equals(passwordResetVersion(userDetails), claims.get("passwordResetVersion", String.class));
    }

    private String passwordResetVersion(UserDetails details) {
        return details instanceof CustomUserDetailsService.AccountDetails account ? account.passwordResetVersion() : null;
    }

    private Claims extractAllClaims(String token) {

        return Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}
