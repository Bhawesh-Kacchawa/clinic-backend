package com.example.dentalbackend.service;

import com.example.dentalbackend.dto.LoginRequest;
import com.example.dentalbackend.dto.LoginResponse;
import com.example.dentalbackend.entity.Clinic;
import com.example.dentalbackend.entity.StaffRole;
import com.example.dentalbackend.entity.StaffUser;
import com.example.dentalbackend.exception.InvalidCredentialsException;
import com.example.dentalbackend.repository.StaffUserRepository;
import com.example.dentalbackend.security.JwtService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

@Service
public class AuthService {

    private static final ZoneId CLINIC_TIME_ZONE = ZoneId.of("Asia/Kolkata");

    private final StaffUserRepository staffUserRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final Clock clock;

    public AuthService(
            StaffUserRepository staffUserRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            Clock clock
    ) {
        this.staffUserRepository = staffUserRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public LoginResponse login(LoginRequest request) {
        StaffUser staffUser = staffUserRepository.findByEmailIgnoreCase(request.email().trim())
                .filter(StaffUser::isActive)
                .filter(user -> passwordEncoder.matches(request.password(), user.getPasswordHash()))
                .orElseThrow(InvalidCredentialsException::new);

        String token = jwtService.createToken(staffUser);
        Clinic clinic = staffUser.getClinic();
        LocalDate today = clock.instant().atZone(CLINIC_TIME_ZONE).toLocalDate();
        Boolean planExpired = clinic == null ? null
                : "SUSPENDED".equals(clinic.getStatus())
                || "EXPIRED".equals(clinic.getStatus())
                || clinic.getPlanExpiryDate() != null && clinic.getPlanExpiryDate().isBefore(today);
        Long daysLeft = clinic == null || clinic.getPlanExpiryDate() == null
                ? null
                : ChronoUnit.DAYS.between(today, clinic.getPlanExpiryDate());
        return new LoginResponse(
                token,
                token,
                "Bearer",
                jwtService.getExpirationSeconds(),
                staffUser.getRole().name(),
                staffUser.getRole() == StaffRole.DOCTOR ? staffUser.getFullName() : null,
                clinic == null ? null : clinic.getId(),
                clinic == null ? null : clinic.getName(),
                clinic == null ? null : clinic.getSlug(),
                planExpired,
                daysLeft
        );
    }
}
