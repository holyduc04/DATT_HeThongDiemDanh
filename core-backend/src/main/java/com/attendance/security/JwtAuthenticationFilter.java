package com.attendance.security;

import org.springframework.beans.factory.annotation.Autowired;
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
import java.util.Collections;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    @Autowired
    private JwtUtils jwtUtils;
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        // 1. Lấy Token từ Header của HTTP Request (Thường có dạng "Bearer xyz123...")
        String header = request.getHeader("Authorization");
        String token = null;

        if (header != null && header.startsWith("Bearer ")) {
            token = header.substring(7); // Cắt bỏ chữ "Bearer " để lấy lõi Token
        }

        // 2. Kiểm tra xem Token có thật sự hợp lệ không
        if (token != null && jwtUtils.validateToken(token)) {

            // 3. Nếu hợp lệ, tiến hành bóc tách lấy ID và Quyền (Role)
            Long userId = jwtUtils.getIdFromToken(token);
            String role = jwtUtils.getRoleFromToken(token);

            String status = jwtUtils.getStatusFromToken(token);
            Boolean mustChangePassword = jwtUtils.getMustChangePasswordFromToken(token);

            if (status == null || "INACTIVE".equalsIgnoreCase(status)) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"error\": \"Tài khoản của bạn không tồn tại hoặc đã bị khóa!\"}");
                return;
            }

            if (Boolean.TRUE.equals(mustChangePassword)) {
                String requestURI = request.getRequestURI();
                // Chỉ cho phép các API công khai và API đổi mật khẩu (nằm trong /api/v1/auth/)
                if (requestURI.startsWith("/api/v1/") && !requestURI.startsWith("/api/v1/auth/")) {
                    response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                    response.setContentType("application/json;charset=UTF-8");
                    response.getWriter().write("{\"error\": \"Bạn phải đổi mật khẩu mặc định trước khi sử dụng hệ thống!\"}");
                    return;
                }
            }

            // 4. Báo cáo cho Spring Security biết: "Người này là hàng xịn, có quyền truy cập!"
            UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                    userId, null, Collections.singletonList(new SimpleGrantedAuthority(role)));

            SecurityContextHolder.getContext().setAuthentication(authentication);
        }

        // Báo cho request tiếp tục đi vào Controller
        filterChain.doFilter(request, response);
    }
}