package com.attendance.config;

import com.attendance.security.JwtAuthenticationFilter;
import com.attendance.model.UserRole;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity(prePostEnabled = true)
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    @Value("${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
    private String allowedOrigins;

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        List<String> origins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();

        configuration.setAllowedOriginPatterns(origins.isEmpty() ? List.of("*") : origins);
        configuration.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH"));
        configuration.setAllowedHeaders(Arrays.asList("Authorization", "Content-Type", "X-Requested-With", "Accept", "Origin", "Access-Control-Request-Method", "Access-Control-Request-Headers", "ngrok-skip-browser-warning"));
        configuration.setExposedHeaders(List.of("Authorization"));
        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/change-password").authenticated()
                        .requestMatchers("/api/v1/auth/**").permitAll()
                        .requestMatchers("/uploads/**").permitAll()
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()

                        // Role & Permission Management (RBAC)
                        .requestMatchers("/api/v1/permissions/**").hasAnyAuthority("role:manage", UserRole.ADMIN.value())
                        .requestMatchers("/api/v1/roles/**").hasAnyAuthority("role:manage", UserRole.ADMIN.value())

                        // User administration is restricted to admins or holders of user:read/write
                        .requestMatchers(HttpMethod.POST, "/api/v1/admin/face/**").hasAnyAuthority("system:config", UserRole.ADMIN.value())
                        .requestMatchers(HttpMethod.POST, "/api/v1/admin/users/**").hasAnyAuthority("user:create", UserRole.ADMIN.value())
                        .requestMatchers(HttpMethod.PUT, "/api/v1/admin/users/**").hasAnyAuthority("user:update", UserRole.ADMIN.value())
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/admin/users/**").hasAnyAuthority("user:delete", UserRole.ADMIN.value())
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/users/**").hasAnyAuthority("user:read", UserRole.ADMIN.value(), UserRole.EXECUTIVE.value())
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/audit-logs").hasAnyAuthority("audit:read", UserRole.ADMIN.value(), UserRole.EXECUTIVE.value())

                        // Admin, executive and manager workspaces.
                        .requestMatchers("/api/v1/admin/dashboard/**").hasAnyAuthority(UserRole.ADMIN.value(), UserRole.EXECUTIVE.value(), UserRole.MANAGER.value(), "ROLE_LINE_MANAGER")
                        .requestMatchers("/api/v1/admin/**").hasAuthority(UserRole.ADMIN.value())
                        .requestMatchers(HttpMethod.GET, "/api/v1/reports/download")
                        .hasAnyAuthority(UserRole.ADMIN.value(), UserRole.EXECUTIVE.value(), UserRole.MANAGER.value(), "ROLE_LINE_MANAGER", "attendance:read_all", "attendance:read_dept")

                        // Payroll reporting endpoints
                        .requestMatchers(HttpMethod.GET, "/api/v1/reports/payroll/export")
                        .hasAnyAuthority("payroll:export", "payroll:approve", UserRole.ADMIN.value(), UserRole.EXECUTIVE.value(), UserRole.MANAGER.value())
                        .requestMatchers(HttpMethod.GET, "/api/v1/reports/payroll/**")
                        .hasAnyAuthority("payroll:read_all", "payroll:calculate", "payroll:approve", UserRole.ADMIN.value(), UserRole.EXECUTIVE.value(), UserRole.MANAGER.value(), "ROLE_PAYROLL_OFFICER")

                        // Shift & Branch configuration
                        .requestMatchers(HttpMethod.POST, "/api/v1/shifts/**").hasAnyAuthority("shift:write", UserRole.ADMIN.value())
                        .requestMatchers(HttpMethod.PUT, "/api/v1/shifts/**").hasAnyAuthority("shift:write", UserRole.ADMIN.value())
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/shifts/**").hasAnyAuthority("shift:write", UserRole.ADMIN.value())
                        .requestMatchers(HttpMethod.POST, "/api/v1/branches/**").hasAnyAuthority("org:write", UserRole.ADMIN.value())
                        .requestMatchers(HttpMethod.PUT, "/api/v1/branches/**").hasAnyAuthority("org:write", UserRole.ADMIN.value())
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/branches/**").hasAnyAuthority("org:write", UserRole.ADMIN.value())

                        // Approval queues
                        .requestMatchers(HttpMethod.GET, "/api/v1/leaves/all")
                        .hasAnyAuthority("leave:read_all", "leave:approve", UserRole.ADMIN.value(), UserRole.EXECUTIVE.value(), UserRole.MANAGER.value(), "ROLE_LINE_MANAGER")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/leaves/*/status")
                        .hasAnyAuthority("leave:approve", UserRole.ADMIN.value(), UserRole.EXECUTIVE.value(), UserRole.MANAGER.value(), "ROLE_LINE_MANAGER")
                        .requestMatchers(HttpMethod.GET, "/api/v1/corrections/pending")
                        .hasAnyAuthority("correction:approve", UserRole.ADMIN.value(), UserRole.EXECUTIVE.value(), UserRole.MANAGER.value(), "ROLE_LINE_MANAGER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/corrections/*/approve")
                        .hasAnyAuthority("correction:approve", UserRole.ADMIN.value(), UserRole.EXECUTIVE.value(), UserRole.MANAGER.value(), "ROLE_LINE_MANAGER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/attendance/manual-checkout/**")
                        .hasAnyAuthority("attendance:manual_checkout", UserRole.ADMIN.value(), UserRole.EXECUTIVE.value(), UserRole.MANAGER.value(), "ROLE_LINE_MANAGER")
                        .requestMatchers(HttpMethod.GET, "/api/v1/attendance/pending-remote")
                        .hasAnyAuthority("attendance:approve_remote", UserRole.ADMIN.value(), UserRole.EXECUTIVE.value(), UserRole.MANAGER.value(), "ROLE_LINE_MANAGER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/attendance/approve-remote/**")
                        .hasAnyAuthority("attendance:approve_remote", UserRole.ADMIN.value(), UserRole.EXECUTIVE.value(), UserRole.MANAGER.value(), "ROLE_LINE_MANAGER")

                        .requestMatchers("/api/v1/**").authenticated()
                        .anyRequest().permitAll())
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}
