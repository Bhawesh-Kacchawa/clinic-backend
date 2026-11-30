package com.example.dentalbackend.config;

import com.example.dentalbackend.exception.BookingRateLimitException;
import com.example.dentalbackend.service.PublicBookingRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@EnableScheduling
public class PublicBookingRateLimitConfig implements WebMvcConfigurer {

    private final PublicBookingRateLimiter rateLimiter;

    public PublicBookingRateLimitConfig(PublicBookingRateLimiter rateLimiter) {
        this.rateLimiter = rateLimiter;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                if ("POST".equals(request.getMethod()) && !rateLimiter.allow(request.getRemoteAddr())) {
                    throw new BookingRateLimitException();
                }
                return true;
            }
        }).addPathPatterns("/api/public/bookings", "/api/public/clinics/*/appointments");
    }
}
