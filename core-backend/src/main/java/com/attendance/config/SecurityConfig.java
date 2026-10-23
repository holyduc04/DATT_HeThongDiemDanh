package com.attendance.config;

import com.attendance.security.JwtAuthenticationFilter;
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
                        .requestMatchers(HttpMethod.GET, "/api/v1/profile").hasAuthority("user:read_own")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/profile/bank-account").hasAuthority("user:update_bank_own")
                        .requestMatchers("/uploads/**").permitAll()
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()

                        // Legacy SaaS endpoints are retired for the single-organization product.
                        .requestMatchers("/api/v1/system/tenants", "/api/v1/system/tenants/**").denyAll()

                        // Permission management
                        .requestMatchers("/api/v1/permissions/**").hasAuthority("role:manage")
                        .requestMatchers("/api/v1/roles/**").hasAuthority("role:manage")

                        .requestMatchers(HttpMethod.POST, "/api/v1/admin/face/**").hasAuthority("face:manage")
                        .requestMatchers(HttpMethod.POST, "/api/v1/admin/users/**").hasAuthority("user:create")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/admin/users/**").hasAuthority("user:update")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/admin/users/**").hasAuthority("user:delete")
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/users/**").hasAnyAuthority("user:read", "user:read_core")
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/audit-logs").hasAnyAuthority("audit:read", "audit:read_tenant")

                        .requestMatchers("/api/v1/admin/dashboard/**").hasAnyAuthority(
                                "user:read", "attendance:read", "schedule:read", "leave:read_scope", "payroll:read_all")
                        .requestMatchers("/api/v1/admin/**").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/v1/reports/download")
                        .hasAuthority("report:export")
                        .requestMatchers(HttpMethod.GET, "/api/v1/reports/personal-history")
                        .hasAuthority("attendance:read_own")

                        // Payroll reporting endpoints
                        .requestMatchers(HttpMethod.GET, "/api/v1/reports/payroll/export")
                        .hasAuthority("payroll:export")
                        .requestMatchers(HttpMethod.GET, "/api/v1/reports/payroll/**")
                        .hasAnyAuthority("payroll:read_all", "payroll:calculate", "payroll:approve")

                        .requestMatchers(HttpMethod.GET, "/api/v1/schedules/capacities").hasAuthority("schedule:assign")
                        .requestMatchers(HttpMethod.GET, "/api/v1/schedules/assignable-departments").hasAuthority("schedule:assign")
                        .requestMatchers(HttpMethod.GET, "/api/v1/schedules/assignable-users").hasAuthority("schedule:assign")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/schedules/capacities/**").hasAuthority("schedule:assign")
                        .requestMatchers(HttpMethod.GET, "/api/v1/schedules")
                        .hasAnyAuthority("schedule:read", "schedule:assign", "schedule:read_own")
                        .requestMatchers(HttpMethod.POST, "/api/v1/schedules").hasAuthority("schedule:assign")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/schedules").hasAuthority("schedule:assign")
                        .requestMatchers(HttpMethod.POST, "/api/v1/shift-requests/submit").hasAuthority("shift:swap_propose")
                        .requestMatchers(HttpMethod.POST, "/api/v1/shift-requests/*/peer-accept").hasAuthority("shift:swap_accept")
                        .requestMatchers(HttpMethod.POST, "/api/v1/shift-requests/*/approve").hasAuthority("shift:swap_approve")
                        .requestMatchers(HttpMethod.POST, "/api/v1/shift-requests/*/reject").hasAuthority("shift:swap_approve")

                        // Shift & Branch configuration
                        .requestMatchers(HttpMethod.POST, "/api/v1/shifts/**").hasAuthority("shift:write")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/shifts/**").hasAuthority("shift:write")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/shifts/**").hasAuthority("shift:write")
                        .requestMatchers(HttpMethod.POST, "/api/v1/branches/**").hasAuthority("org:write")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/branches/**").hasAuthority("org:write")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/branches/**").hasAuthority("org:write")

                        // Approval queues
                        .requestMatchers(HttpMethod.GET, "/api/v1/leaves/all")
                        .hasAnyAuthority("leave:read_all", "leave:read_scope", "leave:approve")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/leaves/*/status")
                        .hasAuthority("leave:approve")
                        .requestMatchers(HttpMethod.GET, "/api/v1/corrections/pending")
                        .hasAuthority("correction:approve")
                        .requestMatchers(HttpMethod.POST, "/api/v1/corrections/*/approve")
                        .hasAuthority("correction:approve")
                        .requestMatchers(HttpMethod.POST, "/api/v1/attendance/manual-checkout/**")
                        .hasAuthority("attendance:manual_checkout")
                        .requestMatchers(HttpMethod.GET, "/api/v1/attendance/pending-remote")
                        .hasAuthority("attendance:approve_remote")
                        .requestMatchers(HttpMethod.POST, "/api/v1/attendance/approve-remote/**")
                        .hasAuthority("attendance:approve_remote")

                        .requestMatchers("/api/v1/**").authenticated()
                        .anyRequest().permitAll())
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}
