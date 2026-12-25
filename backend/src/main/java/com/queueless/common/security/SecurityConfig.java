package com.queueless.common.security;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

import java.io.IOException;

@Configuration
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .cors(Customizer.withDefaults())
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/health").permitAll()
                        .requestMatchers("/ws/**").permitAll()
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/register", "/api/v1/auth/login").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/services").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/services/*").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/services/*/qr").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/queues/*/board").permitAll()
                        .requestMatchers("/api/v1/**").authenticated()
                        .anyRequest().permitAll())
                .oauth2ResourceServer(oauth -> oauth
                        .jwt(Customizer.withDefaults())
                        .authenticationEntryPoint((req, res, ex) -> writeProblem(
                                res, HttpServletResponse.SC_UNAUTHORIZED, "UNAUTHORIZED", "Authentication required.")))
                .exceptionHandling(eh -> eh
                        .authenticationEntryPoint((req, res, ex) -> writeProblem(
                                res, HttpServletResponse.SC_UNAUTHORIZED, "UNAUTHORIZED", "Authentication required."))
                        .accessDeniedHandler((req, res, ex) -> writeProblem(
                                res, HttpServletResponse.SC_FORBIDDEN, "FORBIDDEN", "Access denied.")));
        return http.build();
    }

    private static void writeProblem(HttpServletResponse res, int status, String code, String detail) throws IOException {
        res.setStatus(status);
        res.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        String body = """
                {"type":"https://queueless.local/problems/%s","title":"%s","status":%d,"detail":"%s","code":"%s"}
                """.formatted(
                code.toLowerCase(),
                status == 401 ? "Unauthorized" : "Forbidden",
                status,
                detail,
                code);
        res.getWriter().write(body);
    }
}
