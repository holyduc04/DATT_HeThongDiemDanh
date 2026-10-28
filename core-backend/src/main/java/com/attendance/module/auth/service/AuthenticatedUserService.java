package com.attendance.module.auth.service;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AuthenticatedUserService {

    private final UserRepository userRepository;

    public User getCurrentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new RuntimeException("Nguoi dung chua dang nhap!");
        }

        Object principal = authentication.getPrincipal();
        Long userId = null;
        if (principal instanceof User user) {
            userId = user.getId();
        } else if (principal instanceof Long id) {
            userId = id;
        } else if (principal instanceof Number number) {
            userId = number.longValue();
        } else {
            try {
                userId = Long.parseLong(principal.toString());
            } catch (Exception ignored) {
            }
        }

        if (userId != null) {
            return userRepository.findById(userId)
                    .orElseThrow(() -> new RuntimeException("Nguoi dung khong hop le!"));
        }

        if (principal instanceof User user) {
            return user;
        }

        throw new RuntimeException("Nguoi dung khong hop le!");
    }
}
