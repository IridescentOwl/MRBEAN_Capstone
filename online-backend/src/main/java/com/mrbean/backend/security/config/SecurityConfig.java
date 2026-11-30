package com.mrbean.backend.security.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mrbean.backend.common.response.ApiResponse;
import com.mrbean.backend.security.jwt.JwtAuthenticationFilter;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.io.IOException;

/**
 * Access rules:
 * - /mrbean/v1/** : engine ingest contract. No login: every record is signed by its phone, the optional
 *   upload token is checked in the controller (X-MRBEAN-Lab-Token).
 * - /api/auth/register, /api/auth/login, Swagger: public.
 * - /api/rescuer/** : RESCUER or ADMIN only (role read from the database on every request).
 * - /api/admin/** : ADMIN only.
 * - everything else: any logged-in account.
 */
@Configuration
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final ObjectMapper objectMapper;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http)
            throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .cors(Customizer.withDefaults())
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/mrbean/v1/**",
                                "/api/auth/register",
                                "/api/auth/login",
                                "/swagger-ui/**",
                                "/swagger-ui.html",
                                "/v3/api-docs/**",
                                "/error"
                        ).permitAll()
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/api/rescuer/**").hasAnyRole("RESCUER", "ADMIN")
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated()
                )
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, failure) ->
                                write(response, HttpServletResponse.SC_UNAUTHORIZED, "UNAUTHENTICATED", "Login required."))
                        .accessDeniedHandler((request, response, failure) ->
                                write(response, HttpServletResponse.SC_FORBIDDEN, "FORBIDDEN_ROLE", "Your role does not allow this.")))
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    private void write(HttpServletResponse response, int status, String code, String message) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), ApiResponse.failure(code, message));
    }
}
