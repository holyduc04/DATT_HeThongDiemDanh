package com.attendance.security;

import com.attendance.model.User;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.util.*;

@Component
public class JwtUtils {

    private static final Logger logger = LoggerFactory.getLogger(JwtUtils.class);
    private final Key key;
    private final long jwtExpirationMs;

    public JwtUtils(
            @Value("${attendance.jwt.secret}") String secret,
            @Value("${attendance.jwt.expiration-ms:86400000}") long jwtExpirationMs) {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("JWT_SECRET must be at least 32 bytes for HS256.");
        }
        if (secret.startsWith("attendance-dev-only")) {
            logger.warn("Using development JWT secret. Set JWT_SECRET in production.");
        }
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.jwtExpirationMs = jwtExpirationMs;
    }

    public String generateToken(User user) {
        return generateToken(user, null, null);
    }

    public String generateToken(User user, Collection<String> roles, Collection<String> permissions) {
        var builder = Jwts.builder()
                .setSubject(user.getEmail())
                .claim("id", user.getId())
                .claim("tenantId", user.getTenantId())
                .claim("role", user.getRole())
                .claim("status", user.getStatus())
                .claim("mustChangePassword", user.getMustChangePassword())
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + jwtExpirationMs));

        if (roles != null && !roles.isEmpty()) {
            builder.claim("roles", new ArrayList<>(roles));
        }
        if (permissions != null && !permissions.isEmpty()) {
            builder.claim("permissions", new ArrayList<>(permissions));
        }

        return builder.signWith(key, SignatureAlgorithm.HS256).compact();
    }

    public Long getIdFromToken(String token) {
        return Jwts.parserBuilder().setSigningKey(key).build()
                .parseClaimsJws(token).getBody().get("id", Long.class);
    }

    public Long getTenantIdFromToken(String token) {
        return Jwts.parserBuilder().setSigningKey(key).build()
                .parseClaimsJws(token).getBody().get("tenantId", Long.class);
    }

    public String getRoleFromToken(String token) {
        return Jwts.parserBuilder().setSigningKey(key).build()
                .parseClaimsJws(token).getBody().get("role", String.class);
    }

    @SuppressWarnings("unchecked")
    public List<String> getRolesFromToken(String token) {
        Object rolesObj = Jwts.parserBuilder().setSigningKey(key).build()
                .parseClaimsJws(token).getBody().get("roles");
        if (rolesObj instanceof List) {
            return (List<String>) rolesObj;
        }
        String role = getRoleFromToken(token);
        return role != null ? List.of(role) : Collections.emptyList();
    }

    @SuppressWarnings("unchecked")
    public List<String> getPermissionsFromToken(String token) {
        Object permsObj = Jwts.parserBuilder().setSigningKey(key).build()
                .parseClaimsJws(token).getBody().get("permissions");
        if (permsObj instanceof List) {
            return (List<String>) permsObj;
        }
        return Collections.emptyList();
    }

    public String getStatusFromToken(String token) {
        return Jwts.parserBuilder().setSigningKey(key).build()
                .parseClaimsJws(token).getBody().get("status", String.class);
    }

    public Boolean getMustChangePasswordFromToken(String token) {
        return Jwts.parserBuilder().setSigningKey(key).build()
                .parseClaimsJws(token).getBody().get("mustChangePassword", Boolean.class);
    }

    public boolean validateToken(String token) {
        try {
            Jwts.parserBuilder().setSigningKey(key).build().parseClaimsJws(token);
            return true;
        } catch (Exception e) {
            logger.warn("Invalid JWT: {}", e.getMessage());
            return false;
        }
    }
}
