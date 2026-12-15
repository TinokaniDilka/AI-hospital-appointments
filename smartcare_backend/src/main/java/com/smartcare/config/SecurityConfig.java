package com.smartcare.config;

import com.smartcare.security.JwtAuthenticationFilter;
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

import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    /** Comma-separated allowed origins — set via ALLOWED_ORIGINS env var in production. */
    @Value("${smartcare.cors.allowed-origins:http://localhost:5173}")
    private String allowedOrigins;

    /** AI service allowed origins — restrict to specific domains in production. */
    @Value("${smartcare.ai.allowed-origins:http://localhost:5173}")
    private String aiAllowedOrigins;

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .csrf(AbstractHttpConfigurer::disable)
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth

                // ── Auth — public ──────────────────────────────────────────────
                .requestMatchers(
                        "/api/v1/auth/register",
                        "/api/v1/auth/register/doctor",
                        "/api/v1/auth/login",
                        "/api/v1/auth/forgot-password",
                        "/api/v1/auth/reset-password"
                ).permitAll()
                .requestMatchers("/api/v1/auth/fcm-token").authenticated()
                .requestMatchers("/api/v1/auth/register/admin").hasRole("ADMIN")

                // ── Hospitals / Branches / Departments ─────────────────────────
                .requestMatchers(HttpMethod.GET,
                        "/api/v1/hospitals", "/api/v1/hospitals/**",
                        "/api/v1/branches",  "/api/v1/branches/**",
                        "/api/v1/departments", "/api/v1/departments/**"
                ).permitAll()
                .requestMatchers(HttpMethod.POST,
                        "/api/v1/hospitals/**", "/api/v1/branches/**", "/api/v1/departments/**"
                ).hasRole("ADMIN")
                .requestMatchers(HttpMethod.PUT,
                        "/api/v1/hospitals/**", "/api/v1/branches/**", "/api/v1/departments/**"
                ).hasRole("ADMIN")
                .requestMatchers(HttpMethod.DELETE,
                        "/api/v1/hospitals/**", "/api/v1/branches/**", "/api/v1/departments/**"
                ).hasRole("ADMIN")

                // ── Doctors / Schedules ────────────────────────────────────────
                .requestMatchers(HttpMethod.GET,
                        "/api/v1/doctors", "/api/v1/doctors/**",
                        "/api/v1/schedules", "/api/v1/schedules/**"
                ).authenticated()
                .requestMatchers(HttpMethod.POST, "/api/v1/doctors", "/api/v1/doctors/**").hasAnyRole("ADMIN", "STAFF")
                .requestMatchers(HttpMethod.PUT,  "/api/v1/doctors", "/api/v1/doctors/**").hasAnyRole("ADMIN", "STAFF")
                .requestMatchers(HttpMethod.DELETE, "/api/v1/doctors/**").hasAnyRole("ADMIN", "STAFF")
                .requestMatchers(HttpMethod.POST, "/api/v1/schedules/**").hasAnyRole("DOCTOR", "ADMIN")
                .requestMatchers(HttpMethod.PUT,  "/api/v1/schedules/**").hasAnyRole("DOCTOR", "ADMIN")

                // ── Queues ─────────────────────────────────────────────────────
                .requestMatchers(HttpMethod.GET, "/api/v1/queues/**").authenticated()
                .requestMatchers("/api/v1/queues/*/call-next").hasAnyRole("DOCTOR", "STAFF", "ADMIN")
                .requestMatchers("/api/v1/queues/*/status").hasAnyRole("DOCTOR", "STAFF", "ADMIN")
                .requestMatchers("/api/v1/queues/*/priority").hasAnyRole("DOCTOR", "STAFF", "ADMIN")
                .requestMatchers("/api/v1/queues/*/session").hasAnyRole("DOCTOR", "STAFF", "ADMIN")

                // ── Appointments — GETs ────────────────────────────────────────
                .requestMatchers(HttpMethod.GET, "/api/v1/appointments", "/api/v1/appointments/**").authenticated()

                // ── Appointments — patient actions (book, pay, cancel, reschedule, check-in)
                .requestMatchers("/api/v1/appointments/book").hasAnyRole("PATIENT", "ADMIN")
                .requestMatchers("/api/v1/appointments/confirm-payment").hasAnyRole("PATIENT", "ADMIN")
                .requestMatchers("/api/v1/appointments/*/pay").hasAnyRole("PATIENT", "ADMIN")
                .requestMatchers("/api/v1/appointments/*/cancel").hasAnyRole("PATIENT", "DOCTOR", "ADMIN")
                .requestMatchers("/api/v1/appointments/*/reschedule").hasAnyRole("PATIENT", "DOCTOR", "ADMIN")
                .requestMatchers("/api/v1/appointments/*/check-in").hasAnyRole("PATIENT", "ADMIN")

                // ── Appointments — doctor / admin actions (complete, status) ───
                // FIX: DOCTOR was previously excluded from POST /appointments/**, causing 403 on /complete
                .requestMatchers("/api/v1/appointments/*/complete").hasAnyRole("DOCTOR", "ADMIN")
                .requestMatchers(HttpMethod.PUT, "/api/v1/appointments/*/status").hasAnyRole("DOCTOR", "ADMIN")

                // General POST/PUT fallback for appointments (admin only for anything not listed above)
                .requestMatchers(HttpMethod.POST, "/api/v1/appointments/**").hasAnyRole("PATIENT", "DOCTOR", "ADMIN")
                .requestMatchers(HttpMethod.PUT,  "/api/v1/appointments/**").hasAnyRole("PATIENT", "DOCTOR", "ADMIN")
                .requestMatchers(HttpMethod.DELETE, "/api/v1/appointments/**").hasAnyRole("PATIENT", "ADMIN")

                // ── Patients ───────────────────────────────────────────────────
                .requestMatchers(HttpMethod.GET, "/api/v1/patients", "/api/v1/patients/**").authenticated()
                .requestMatchers(HttpMethod.PUT, "/api/v1/patients/**").hasAnyRole("PATIENT", "ADMIN")

                // ── AI ─────────────────────────────────────────────────────────
                .requestMatchers(HttpMethod.POST, "/api/v1/ai/predict-wait-time").authenticated()
                .requestMatchers(HttpMethod.POST, "/api/v1/ai/retrain").hasRole("ADMIN")
                .requestMatchers(HttpMethod.GET,  "/api/v1/ai/metrics").hasAnyRole("ADMIN", "DOCTOR")

                // ── Analytics and Audit logs — admin only ──────────────────────
                .requestMatchers("/api/v1/analytics/**").hasRole("ADMIN")
                .requestMatchers("/api/v1/audit-logs/**").hasRole("ADMIN")

                // ── Payments ─────────────────────────────────────────────────────
                .requestMatchers(HttpMethod.GET, "/api/v1/payments/**").authenticated()
                .requestMatchers("/api/v1/payments/create-intent").hasAnyRole("PATIENT", "ADMIN")
                .requestMatchers("/api/v1/payments/*/refund").hasAnyRole("ADMIN", "STAFF")
                .requestMatchers("/api/v1/payments/webhook").permitAll() // Stripe webhook

                // ── Medical Records ─────────────────────────────────────────────
                .requestMatchers(HttpMethod.GET, "/api/v1/medical-records/**").authenticated()
                .requestMatchers(HttpMethod.POST, "/api/v1/medical-records/**").hasAnyRole("DOCTOR", "ADMIN")
                .requestMatchers(HttpMethod.PUT, "/api/v1/medical-records/**").hasAnyRole("DOCTOR", "ADMIN")
                .requestMatchers(HttpMethod.DELETE, "/api/v1/medical-records/**").hasRole("ADMIN")

                // ── Staff Management ─────────────────────────────────────────────
                .requestMatchers(HttpMethod.GET, "/api/v1/staff/**").hasAnyRole("ADMIN", "STAFF")
                .requestMatchers(HttpMethod.POST, "/api/v1/staff").hasRole("ADMIN")
                .requestMatchers(HttpMethod.PUT, "/api/v1/staff/**").hasRole("ADMIN")
                .requestMatchers(HttpMethod.DELETE, "/api/v1/staff/**").hasRole("ADMIN")

                // ── Admin Dashboard ─────────────────────────────────────────────
                .requestMatchers("/api/v1/admin/dashboard/**").hasRole("ADMIN")

                // ── Doctor Dashboard ───────────────────────────────────────────
                .requestMatchers("/api/v1/doctor/dashboard/**").hasRole("DOCTOR")

                // ── Patient Dashboard ──────────────────────────────────────────
                .requestMatchers("/api/v1/patient/dashboard/**").hasRole("PATIENT")

                // ── Notifications ──────────────────────────────────────────────
                .requestMatchers("/api/v1/notifications/**").authenticated()

                // ── WebSocket ───────────────────────────────────────────────────
                .requestMatchers("/ws/**").permitAll()

                // ── Catch-all ──────────────────────────────────────────────────
                .anyRequest().authenticated()
            )
            .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();

        // FIX: was allowedOriginPatterns("*") which contradicts the application.properties setting.
        // Now reads from ${smartcare.cors.allowed-origins} — defaults to localhost:5173 for dev.
        List<String> origins = List.of(allowedOrigins.split(","));
        config.setAllowedOrigins(origins);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH"));
        config.setAllowedHeaders(List.of("*"));
        config.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        
        // AI service gets its own restricted CORS configuration
        CorsConfiguration aiConfig = new CorsConfiguration();
        aiConfig.setAllowedOrigins(List.of(aiAllowedOrigins.split(",")));
        aiConfig.setAllowedMethods(List.of("POST"));
        aiConfig.setAllowedHeaders(List.of("*"));
        aiConfig.setAllowCredentials(false); // AI service doesn't need credentials
        source.registerCorsConfiguration("/api/v1/ai/**", aiConfig);
        
        return source;
    }
}
