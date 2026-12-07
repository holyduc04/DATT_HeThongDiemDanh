package com.attendance.security;

import com.attendance.enums.AccountStatus;
import com.attendance.module.auth.model.User;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtUtils jwtUtils;
    private final com.attendance.module.auth.repository.UserRepository userRepository;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        // 1. Lấy Token từ Header của HTTP Request
        String header = request.getHeader("Authorization");
        String token = null;

        if (header != null && header.startsWith("Bearer ")) {
            token = header.substring(7);
        }

        // 2. Kiểm tra xem Token có thật sự hợp lệ không
        if (token != null && jwtUtils.validateToken(token)) {

            // 3. Nếu hợp lệ, tiến hành bóc tách lấy ID, Roles và Permissions
            Long userId = jwtUtils.getIdFromToken(token);
            String role = jwtUtils.getRoleFromToken(token);
            List<String> roles = jwtUtils.getRolesFromToken(token);
            List<String> permissions = jwtUtils.getPermissionsFromToken(token);

            String status = jwtUtils.getStatusFromToken(token);
            User dbUser = userId == null ? null : userRepository.findById(userId).orElse(null);

            // Từ chối cả token cũ của vai trò nền tảng đã ngừng sử dụng.
            if (status == null || AccountStatus.fromValue(status) == AccountStatus.INACTIVE
                    || dbUser == null || dbUser.getStatus() != AccountStatus.ACTIVE
                    || "ROLE_SUPER_ADMIN".equals(role) || roles.contains("ROLE_SUPER_ADMIN")) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"error\": \"Tài khoản của bạn không tồn tại hoặc đã bị khóa!\"}");
                return;
            }

            boolean effectiveMustChangePassword = Boolean.TRUE.equals(dbUser.getMustChangePassword());
            if (effectiveMustChangePassword) {
                String requestURI = request.getRequestURI();
                if (requestURI.startsWith("/api/v1/") && !requestURI.startsWith("/api/v1/auth/")) {
                    response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                    response.setContentType("application/json;charset=UTF-8");
                    response.getWriter().write(
                            "{\"success\": false, \"code\": \"AUTH_006\", \"message\": \"Bạn phải đổi mật khẩu mặc định trước khi sử dụng hệ thống!\", \"error\": \"Bạn phải đổi mật khẩu mặc định trước khi sử dụng hệ thống!\"}");
                    return;
                }
            }

            // 4. Tổng hợp quyền (roles + fine-grained permissions) vào SecurityContext
            Set<SimpleGrantedAuthority> authorities = new HashSet<>();
            if (role != null && !role.isBlank()) {
                authorities.add(new SimpleGrantedAuthority(role));
            }
            for (String r : roles) {
                if (r != null && !r.isBlank()) {
                    authorities.add(new SimpleGrantedAuthority(r));
                }
            }
            for (String p : permissions) {
                if (p != null && !p.isBlank()) {
                    authorities.add(new SimpleGrantedAuthority(p));
                }
            }

            // Tạo đối tượng User nhẹ (in-memory) từ thông tin Token + trạng thái thực tế trong DB
            User userPrincipal = User.builder()
                    .id(userId)
                    .role(role)
                    .status(com.attendance.enums.AccountStatus.fromValue(status))
                    .mustChangePassword(effectiveMustChangePassword)
                    .build();

            UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                    userPrincipal, null, authorities);

            SecurityContextHolder.getContext().setAuthentication(authentication);
        }

        filterChain.doFilter(request, response);
    }
}
