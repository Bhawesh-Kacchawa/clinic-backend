package com.example.dentalbackend.config;

import com.example.dentalbackend.security.JwtAuthenticationFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
public class SecurityConfig {

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            JwtAuthenticationFilter jwtAuthenticationFilter,
            @Value("${app.jwt.secret}") String jwtSecret,
            Environment environment
    ) throws Exception {
        boolean developmentOnly = environment.matchesProfiles("dev")
                && !environment.matchesProfiles("prod");
        if (!developmentOnly && jwtSecret.equals(
                "ZGVudGFsLWJhY2tlbmQtZGV2ZWxvcG1lbnQtb25seS1zZWNyZXQtY2hhbmdlLWJlZm9yZS1kZXBsb3k=")) {
            throw new IllegalStateException("The development JWT secret cannot be used outside the dev profile.");
        }
        return http
            .cors(Customizer.withDefaults())
            .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/api/public/**", "/api/auth/login").permitAll()
                        .requestMatchers("/api/admin/**").hasRole("SUPER_ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/clinic/settings").hasRole("DOCTOR")
                        .requestMatchers("/api/clinic/**", "/api/staff/**", "/api/clinics/**")
                        .hasAnyRole("DOCTOR", "RECEPTIONIST")
                        .anyRequest().authenticated())
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, exception) ->
                                response.sendError(401)))
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }
}
