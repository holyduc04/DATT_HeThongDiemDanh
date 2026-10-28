package com.attendance.module.auth.service;

import com.attendance.module.auth.model.User;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

@Service
public class PasswordResetTokenService {

    private final SecureRandom secureRandom = new SecureRandom();

    public String issueResetToken(User user, Duration ttl) {
        byte[] tokenBytes = new byte[32];
        secureRandom.nextBytes(tokenBytes);

        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);
        user.setResetToken(token);
        user.setResetTokenExpiry(Timestamp.from(Instant.now().plus(ttl)));
        return token;
    }

    public boolean isResetTokenValid(User user, String token) {
        if (user == null || token == null || token.isBlank()) {
            return false;
        }
        if (user.getResetToken() == null || user.getResetTokenExpiry() == null) {
            return false;
        }
        return token.equals(user.getResetToken())
                && user.getResetTokenExpiry().toInstant().isAfter(Instant.now());
    }

    public void clearResetToken(User user) {
        user.setResetToken(null);
        user.setResetTokenExpiry(null);
    }
}
