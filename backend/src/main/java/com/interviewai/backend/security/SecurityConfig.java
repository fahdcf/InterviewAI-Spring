package com.interviewai.backend.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.SecurityContextHolderFilter;

import java.io.IOException;
import java.util.Map;

// Defines the HTTP and service method security entry points.
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    // Password sign-in uses the database-backed account details and password encoder.
    @Bean
    AuthenticationManager authenticationManager(
            AccountDetailsService accountDetailsService,
            AccountPasswordEncoder accountPasswordEncoder) {
        DaoAuthenticationProvider daoAuthenticationProvider =
                new DaoAuthenticationProvider(accountDetailsService);
        daoAuthenticationProvider.setPasswordEncoder(accountPasswordEncoder);
        return new ProviderManager(daoAuthenticationProvider);
    }

    // The backend checks bearer credentials on each protected request.
    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            ObjectMapper objectMapper,
            JwtService jwtService,
            AccountDetailsService accountDetailsService)
            throws Exception {
        AuthenticationEntryPoint authenticationEntryPoint =
                (request, response, error) -> {
                    response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
                    writeError(response, objectMapper, 401, "Sign in to continue.");
                };
        http.sessionManagement(
                        sessions -> sessions.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .addFilterAfter(
                        new JwtAuthenticationFilter(
                                jwtService, accountDetailsService, authenticationEntryPoint),
                        SecurityContextHolderFilter.class)
                .authorizeHttpRequests(
                        requests ->
                                requests.dispatcherTypeMatchers(DispatcherType.ERROR)
                                        .permitAll()
                                        .requestMatchers(
                                                HttpMethod.GET,
                                                "/api/v1/health",
                                                "/v3/api-docs",
                                                "/v3/api-docs.yaml")
                                        .permitAll()
                                        .requestMatchers(
                                                HttpMethod.POST,
                                                "/api/v1/auth/login",
                                                "/api/v1/auth/register")
                                        .permitAll()
                                        .anyRequest()
                                        .authenticated())
                .exceptionHandling(
                        errors ->
                                errors.authenticationEntryPoint(authenticationEntryPoint)
                                        .accessDeniedHandler(
                                                (request, response, error) ->
                                                        writeError(
                                                                response,
                                                                objectMapper,
                                                                403,
                                                                "This request is not allowed.")));
        return http.build();
    }

    // The desktop expects a JSON message for authentication and permission failures.
    private void writeError(
            HttpServletResponse response, ObjectMapper objectMapper, int status, String message)
            throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), Map.of("message", message));
    }
}
