package com.attendance.config;

import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Permission;
import com.attendance.module.schedule.model.Shift;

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
import org.springframework.security.web.access.expression.WebExpressionAuthorizationManager;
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
        configuration.setAllowedHeaders(Arrays.asList("Authorization", "Content-Type", "X-Requested-With", "Accept", "Origin", "Access-Control-Request-Method", "Access-Control-Request-Headers", "ngrok-skip-browser-warning", "X-Idempotency-Key"));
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
                        .requestMatchers(HttpMethod.PUT, "/api/v1/profile/contact").hasAuthority("user:update_contact_own")
                        .requestMatchers("/uploads/**").permitAll()
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()

                        // Legacy SaaS endpoints are retired for the single-organization product.
                        .requestMatchers("/api/v1/system/tenants", "/api/v1/system/tenants/**").denyAll()
                        .requestMatchers("/api/v1/system/monitoring/**").hasAuthority("system:config")

                        // Permission management
                        .requestMatchers("/api/v1/permissions/**").hasAuthority("role:manage")
                        .requestMatchers("/api/v1/roles/**").hasAuthority("role:manage")

                        // Policy catalog: public visibility still requires an authenticated account and policy:read.
                        .requestMatchers(HttpMethod.GET, "/api/v1/policies/permissions", "/api/v1/policies/departments")
                        .hasAnyAuthority("policy:manage", "system:config")
                        .requestMatchers(HttpMethod.GET, "/api/v1/policies", "/api/v1/policies/*")
                        .hasAuthority("policy:read")
                        .requestMatchers(HttpMethod.POST, "/api/v1/policies")
                        .hasAnyAuthority("policy:manage", "system:config")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/policies/*")
                        .hasAnyAuthority("policy:manage", "system:config")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/policies/*")
                        .hasAnyAuthority("policy:manage", "system:config")

                        // Policy AI Chatbot
                        .requestMatchers(HttpMethod.POST, "/api/v1/chatbot/chat")
                        .hasAuthority("policy:read")
                        .requestMatchers("/api/v1/chatbot/handoffs/**")
                        .authenticated()

                        .requestMatchers(HttpMethod.POST, "/api/v1/admin/face/**").hasAuthority("face:manage")
                        .requestMatchers(HttpMethod.POST, "/api/v1/admin/users/**")
                        .hasAnyAuthority("user:create", "user:onboard")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/admin/users/**").hasAuthority("user:update")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/admin/users/**").hasAuthority("user:delete")
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/users/**")
                        .hasAnyAuthority("user:read", "user:read_core", "user:onboard")
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/audit-logs").hasAnyAuthority("audit:read", "audit:read_tenant")

                        .requestMatchers("/api/v1/admin/dashboard/**").hasAnyAuthority(
                                "user:read", "attendance:read", "schedule:read", "leave:read_scope", "payroll:read_all")
                        .requestMatchers("/api/v1/admin/**").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/v1/reports/dashboard/overview")
                        .hasAnyAuthority("report:executive", "report:department")
                        .requestMatchers(HttpMethod.GET, "/api/v1/reports/download")
                        .hasAnyAuthority("report:export", "attendance:export")
                        .requestMatchers(HttpMethod.GET, "/api/v1/reports/personal-history")
                        .hasAuthority("attendance:read_own")

                        // Payroll reporting endpoints
                        .requestMatchers(HttpMethod.GET, "/api/v1/reports/payroll/export")
                        .hasAuthority("payroll:export")
                        .requestMatchers(HttpMethod.GET, "/api/v1/reports/payroll/**")
                        .hasAnyAuthority("payroll:read_all", "payroll:calculate", "payroll:verify", "payroll:hr_confirm", "payroll:approve")
                        .requestMatchers(HttpMethod.POST, "/api/v1/payroll/adjustments")
                        .hasAuthority("payroll:adjustment_create")
                        .requestMatchers(HttpMethod.GET, "/api/v1/payroll/adjustments/candidates/leaves",
                                "/api/v1/payroll/adjustments/*/comparison-revisions")
                        .hasAuthority("payroll:adjustment_create")
                        .requestMatchers(HttpMethod.GET, "/api/v1/payroll/adjustments", "/api/v1/payroll/adjustments/*")
                        .hasAnyAuthority("payroll:adjustment_create", "payroll:hr_confirm", "payroll:approve",
                                "disbursement:create", "disbursement:sign_approve", "payroll:export_unc",
                                "payroll:reconcile_paid")
                        .requestMatchers(HttpMethod.POST, "/api/v1/payroll/adjustments/*/calculate")
                        .hasAuthority("payroll:adjustment_create")
                        .requestMatchers(HttpMethod.POST, "/api/v1/payroll/adjustments/runs/*/hr-confirm",
                                "/api/v1/payroll/adjustments/runs/*/hr-reject")
                        .hasAuthority("payroll:hr_confirm")
                        .requestMatchers(HttpMethod.POST, "/api/v1/payroll/adjustments/runs/*/approve",
                                "/api/v1/payroll/adjustments/runs/*/director-reject")
                        .hasAuthority("payroll:approve")
                        .requestMatchers(HttpMethod.GET, "/api/v1/payroll/adjustments/*/runs",
                                "/api/v1/payroll/adjustments/runs/*")
                        .hasAnyAuthority("payroll:adjustment_create", "payroll:hr_confirm", "payroll:approve",
                                "disbursement:create", "disbursement:sign_approve", "payroll:export_unc",
                                "payroll:reconcile_paid")

                        .requestMatchers(HttpMethod.GET, "/api/v1/timesheets/period",
                                "/api/v1/timesheets/periods/*/confirmations",
                                "/api/v1/timesheets/periods/*/lines")
                        .hasAnyAuthority("timesheet:confirm_dept", "timesheet:reject_dept",
                                "timesheet:lock_company", "timesheet:unlock", "timesheet:read_locked")
                        .requestMatchers(HttpMethod.GET, "/api/v1/timesheets/periods/*/departments/*/draft")
                        .hasAnyAuthority("timesheet:confirm_dept", "timesheet:reject_dept",
                                "timesheet:lock_company", "timesheet:unlock")
                        .requestMatchers(HttpMethod.POST, "/api/v1/timesheets/periods")
                        .hasAuthority("timesheet:lock_company")
                        .requestMatchers(HttpMethod.POST, "/api/v1/timesheets/late-requests")
                        .hasAnyAuthority("leave:submit", "leave:submit_own", "correction:submit")
                        .requestMatchers(HttpMethod.GET, "/api/v1/timesheets/late-requests")
                        .hasAnyAuthority("leave:submit", "leave:submit_own", "correction:submit", "timesheet:unlock")
                        .requestMatchers(HttpMethod.POST, "/api/v1/timesheets/late-requests/*/authorize",
                                "/api/v1/timesheets/late-requests/*/reject")
                        .hasAuthority("timesheet:unlock")

                        .requestMatchers(HttpMethod.GET, "/api/v1/schedules/capacities").hasAuthority("schedule:assign")
                        .requestMatchers(HttpMethod.GET, "/api/v1/schedules/assignable-departments").hasAuthority("schedule:assign")
                        .requestMatchers(HttpMethod.GET, "/api/v1/schedules/assignable-users").hasAuthority("schedule:assign")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/schedules/capacities/**").hasAuthority("schedule:assign")
                        .requestMatchers(HttpMethod.GET, "/api/v1/schedules")
                        .hasAnyAuthority("schedule:read", "schedule:assign", "schedule:read_own")
                        .requestMatchers(HttpMethod.POST, "/api/v1/schedules").hasAuthority("schedule:assign")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/schedules").hasAuthority("schedule:assign")
                        .requestMatchers(HttpMethod.POST, "/api/v1/shift-requests/submit").hasAuthority("shift:swap_propose")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/shift-requests/*/cancel").hasAuthority("shift:swap_propose")
                        .requestMatchers(HttpMethod.POST, "/api/v1/shift-requests/*/peer-accept").hasAuthority("shift:swap_accept")
                        .requestMatchers(HttpMethod.POST, "/api/v1/shift-requests/*/approve").hasAuthority("shift:swap_approve")
                        .requestMatchers(HttpMethod.POST, "/api/v1/shift-requests/*/reject").hasAuthority("shift:swap_approve")

                        // Shift & Branch configuration
                        .requestMatchers(HttpMethod.GET, "/api/v1/shifts/all")
                        .hasAnyAuthority("shift:read", "shift:write")
                        .requestMatchers(HttpMethod.POST, "/api/v1/shifts/**").hasAuthority("shift:write")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/shifts/**").hasAuthority("shift:write")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/shifts/**").hasAuthority("shift:write")
                        .requestMatchers(HttpMethod.POST, "/api/v1/branches/**").hasAuthority("org:write")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/branches/**").hasAuthority("org:write")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/branches/**").hasAuthority("org:write")
                        .requestMatchers(HttpMethod.GET, "/api/v1/organization/catalog")
                        .hasAnyAuthority("org:read", "org:write", "user:read", "user:read_core", "user:onboard",
                                "user:create", "contract:salary_read", "insurance:enrollment_manage",
                                "payroll:read_all", "payroll:calculate", "payroll:verify", "payroll:approve",
                                "timesheet:read_locked")
                        .requestMatchers(HttpMethod.GET, "/api/v1/branches", "/api/v1/branches/**")
                        .hasAuthority("org:write")
                        .requestMatchers(HttpMethod.GET, "/api/v1/departments/*/members")
                        .access(new WebExpressionAuthorizationManager(
                                "hasAuthority('org:write') and hasAuthority('user:read')"))
                        .requestMatchers(HttpMethod.GET, "/api/v1/departments", "/api/v1/departments/*")
                        .hasAuthority("org:write")

                        // Approval queues
                        .requestMatchers(HttpMethod.POST, "/api/v1/leaves/submit", "/api/v1/leaves/submit-leave", "/api/v1/leaves/submit-overtime")
                        .hasAnyAuthority("leave:submit", "leave:submit_own")
                        .requestMatchers(HttpMethod.GET, "/api/v1/leaves/my-requests", "/api/v1/leaves/my-balance")
                        .hasAnyAuthority("leave:read_own", "leave:submit", "leave:submit_own")
                        .requestMatchers(HttpMethod.GET, "/api/v1/leaves/preview", "/api/v1/leaves/overtime-shifts")
                        .hasAnyAuthority("leave:submit", "leave:submit_own")
                        .requestMatchers(HttpMethod.GET, "/api/v1/leaves/all")
                        .hasAnyAuthority("leave:read_all", "leave:read_scope", "leave:approve", "leave:approve_ot")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/leaves/*/status")
                        .hasAnyAuthority("leave:approve", "leave:approve_ot")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/leaves/*/pay-policy")
                        .hasAuthority("leave:policy_manage")
                        .requestMatchers(HttpMethod.POST, "/api/v1/leaves/*/accept-unpaid-excess",
                                "/api/v1/leaves/*/accept-unpaid-leave")
                        .hasAnyAuthority("leave:submit", "leave:submit_own")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/leaves/annual-balance/**")
                        .hasAuthority("leave:policy_manage")
                        .requestMatchers("/api/v1/leaves/annual-entitlement/**")
                        .hasAuthority("leave:policy_manage")
                        .requestMatchers(HttpMethod.POST, "/api/v1/leaves/overtime-policies")
                        .hasAuthority("leave:policy_manage")
                        .requestMatchers(HttpMethod.GET, "/api/v1/leaves/overtime-policies")
                        .hasAnyAuthority("leave:policy_manage", "leave:read_own", "policy:read")
                        .requestMatchers(HttpMethod.POST, "/api/v1/leaves/*/attachment")
                        .hasAnyAuthority("leave:submit", "leave:submit_own", "leave:policy_manage")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/leaves/*/cancel")
                        .hasAnyAuthority("leave:cancel_own", "leave:policy_manage")
                        .requestMatchers(HttpMethod.GET, "/api/v1/corrections/pending")
                        .hasAuthority("correction:approve")
                        .requestMatchers(HttpMethod.POST, "/api/v1/corrections/submit")
                        .hasAuthority("correction:submit")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/corrections/*/cancel")
                        .hasAuthority("correction:submit")
                        .requestMatchers(HttpMethod.POST, "/api/v1/corrections/*/approve")
                        .hasAuthority("correction:approve")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/salary-advances/*/cancel")
                        .hasAnyAuthority("salary-advance:submit_own", "salary-advance:create_for_employee")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/attendance/remote-check-in/*/cancel")
                        .hasAuthority("attendance:checkin")
                        .requestMatchers(HttpMethod.POST, "/api/v1/attendance/manual-checkout/**")
                        .hasAnyAuthority("attendance:manual_checkout", "timesheet:confirm_dept", "timesheet:lock_company")
                        .requestMatchers(HttpMethod.POST, "/api/v1/attendance/manual-mark-absent")
                        .hasAnyAuthority("attendance:manual_checkout", "timesheet:confirm_dept", "timesheet:lock_company")
                        .requestMatchers(HttpMethod.GET, "/api/v1/attendance/verification-jobs/**")
                        .hasAnyAuthority("attendance:checkin", "attendance:read_own")
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/verification-jobs/**")
                        .hasAnyAuthority("attendance:read", "attendance:read_all", "attendance:read_dept",
                                "attendance:read_scope", "attendance:approve_remote", "attendance:manual_checkout")
                        .requestMatchers(HttpMethod.POST, "/api/v1/admin/verification-jobs/**")
                        .hasAnyAuthority("attendance:approve_remote", "attendance:manual_checkout")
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
