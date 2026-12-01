package com.example.dentalbackend.service;

import com.example.dentalbackend.dto.LoginRequest;
import com.example.dentalbackend.entity.Clinic;
import com.example.dentalbackend.entity.StaffRole;
import com.example.dentalbackend.entity.StaffUser;
import com.example.dentalbackend.repository.StaffUserRepository;
import com.example.dentalbackend.security.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AuthServiceTest {

    @Test
    void reportsExpiryAndSignedDaysInClinicTime() {
        Clinic clinic = new Clinic();
        clinic.setId(UUID.randomUUID());
        clinic.setName("Clinic");
        clinic.setSlug("clinic-b");
        StaffUser doctor = user(StaffRole.DOCTOR, clinic);
        AuthService service = serviceFor(doctor);

        clinic.setPlanExpiryDate(LocalDate.of(2026, 11, 30));
        var active = service.login(new LoginRequest("doctor@example.test", "password"));
        assertEquals(clinic.getId(), active.clinicId());
        assertEquals("Doctor Name", active.doctorName());
        assertEquals("Clinic", active.clinicName());
        assertEquals("clinic-b", active.clinicSlug());
        assertFalse(active.planExpired());
        assertEquals(1L, active.daysLeft());
        clinic.setPlanExpiryDate(LocalDate.of(2026, 11, 28));
        var expired = service.login(new LoginRequest("doctor@example.test", "password"));
        assertTrue(expired.planExpired());
        assertEquals(-1L, expired.daysLeft());
        clinic.setPlanExpiryDate(null);
        clinic.setStatus("SUSPENDED");
        var suspended = service.login(new LoginRequest("doctor@example.test", "password"));
        assertTrue(suspended.planExpired());
        assertNull(suspended.daysLeft());
        clinic.setStatus("EXPIRED");
        assertTrue(service.login(new LoginRequest("doctor@example.test", "password")).planExpired());
    }

    @Test
    void superAdminHasNullClinicFields() {
        var response = serviceFor(user(StaffRole.SUPER_ADMIN, null))
                .login(new LoginRequest("doctor@example.test", "password"));
        assertEquals("SUPER_ADMIN", response.role());
        assertNull(response.doctorName());
        assertNull(response.clinicId());
        assertNull(response.clinicName());
        assertNull(response.clinicSlug());
        assertNull(response.planExpired());
        assertNull(response.daysLeft());
    }

    private StaffUser user(StaffRole role, Clinic clinic) {
        StaffUser user = new StaffUser();
        user.setFullName("Doctor Name");
        user.setRole(role);
        user.setClinic(clinic);
        user.setActive(true);
        user.setPasswordHash("hash");
        return user;
    }

    private AuthService serviceFor(StaffUser user) {
        StaffUserRepository staff = mock(StaffUserRepository.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        JwtService jwt = mock(JwtService.class);
        when(staff.findByEmailIgnoreCase("doctor@example.test")).thenReturn(Optional.of(user));
        when(encoder.matches("password", "hash")).thenReturn(true);
        when(jwt.createToken(user)).thenReturn("jwt");
        return new AuthService(staff, encoder, jwt,
                Clock.fixed(Instant.parse("2026-11-28T19:00:00Z"), ZoneOffset.UTC));
    }
}
