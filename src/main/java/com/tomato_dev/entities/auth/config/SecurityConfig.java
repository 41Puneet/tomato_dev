
package com.tomato_dev.entities.auth.config;

import com.tomato_dev.entities.auth.security.CustomUserDetailsService;
import com.tomato_dev.entities.auth.security.JwtAuthenticationFilter;

import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.Map;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.http.HttpStatus;

import com.tomato_dev.entities.common.dto.ApiErrorResponse;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final CustomUserDetailsService userDetailsService;
    private final ObjectMapper objectMapper;
    private final PasswordEncoder passwordEncoder;

    public SecurityConfig(
            JwtAuthenticationFilter jwtAuthenticationFilter,
            CustomUserDetailsService userDetailsService,
            ObjectMapper objectMapper,
            PasswordEncoder passwordEncoder) {
        this.objectMapper=objectMapper;
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.userDetailsService = userDetailsService;
        this.passwordEncoder = passwordEncoder;
    }

    @Bean
    public AuthenticationProvider authenticationProvider() {

        DaoAuthenticationProvider provider =
                new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return provider;
    }

    @Bean
    public AuthenticationManager authenticationManager(
            AuthenticationConfiguration configuration)
            throws Exception {
        return configuration.getAuthenticationManager();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http) throws Exception {

        http
            .csrf(csrf -> csrf.disable())
            .sessionManagement(session ->
                    session.sessionCreationPolicy(
                            SessionCreationPolicy.STATELESS
                    )
            )
            .authorizeHttpRequests(auth -> auth
                    .requestMatchers("/api/auth/**").permitAll()
                    .requestMatchers(
                            "/docs",
                            "/docs/**",
                            "/swagger-ui/**",
                            "/v3/api-docs/**")
                    .permitAll()
                    .requestMatchers(
                            "/actuator/health"
                    ).permitAll()
                    .requestMatchers("/api/eval/**").permitAll()
                    .requestMatchers("/api/payments/webhook").permitAll()
                    .requestMatchers(
                            HttpMethod.OPTIONS, "/**"
                    ).permitAll()
                    .anyRequest().authenticated()
            )

            .authenticationProvider(authenticationProvider())

            .addFilterBefore(
                    jwtAuthenticationFilter,
                    UsernamePasswordAuthenticationFilter.class
            )
            .exceptionHandling(exceptions->exceptions
                             .authenticationEntryPoint((request,response,ex)->{
                                response.setStatus(HttpStatus.UNAUTHORIZED.value());
                                response.setContentType("application/json");

                                ApiErrorResponse body=new ApiErrorResponse(
                                    Instant.now(),
                                    401,
                                    "UNAUTHORIZED",
                                    "Authentication is required",
                                    request.getRequestURI(),
                                    Map.of()
                                );
                                objectMapper.writeValue(response.getOutputStream(),body);
                             })
            .accessDeniedHandler((request,response,ex)->{
                response.setStatus(HttpStatus.FORBIDDEN.value());
                response.setContentType("application/json");
                ApiErrorResponse body=new ApiErrorResponse(
                    Instant.now(),
                    403,
                    "FORBIDDEN",
                    "You do not have permission to access this resource",
                    request.getRequestURI(),
                    Map.of()
                );
                objectMapper.writeValue(response.getOutputStream(),body);
            })
            );
        return http.build();
    }
}
