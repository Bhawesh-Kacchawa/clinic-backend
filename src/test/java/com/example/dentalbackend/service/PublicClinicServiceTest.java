package com.example.dentalbackend.service;

import com.example.dentalbackend.dto.PublicSessionDto;
import com.example.dentalbackend.entity.BookingStatus;
import com.example.dentalbackend.entity.Clinic;
import com.example.dentalbackend.entity.SessionType;
import com.example.dentalbackend.repository.ClinicRepository;
import com.example.dentalbackend.repository.ClinicSessionRepository;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PublicClinicServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-29T04:30:00Z");

    @Test
    void showsClinicDetailsAndOpenSlotsWithoutAuthenticationData() {
        Clinic clinic = new Clinic();
        clinic.setId(UUID.randomUUID());
        clinic.setName("Test Clinic");
        clinic.setLogoUrl("https://example.test/logo.png");
        clinic.setPhone("5550000000");
        clinic.setAddress("1 Clinic Road");
        ClinicRepository clinicRepository = mock(ClinicRepository.class);
        ClinicSessionRepository sessionRepository = mock(ClinicSessionRepository.class);
        when(clinicRepository.findBySlug("test-clinic")).thenReturn(Optional.of(clinic));
        when(sessionRepository.findPublicSessions(clinic.getId(), LocalDate.of(2026, 11, 29)))
                .thenReturn(List.of(new PublicSessionDto(
                        UUID.randomUUID(),
                        SessionType.EVENING,
                        LocalTime.of(17, 0),
                        LocalTime.of(21, 0),
                        20,
                        2,
                        BookingStatus.OPEN,
                        NOW.minusSeconds(60),
                        false
                )));

        var response = new PublicClinicService(
                clinicRepository,
                sessionRepository,
                Clock.fixed(NOW, ZoneId.of("UTC"))
        ).getClinic("test-clinic");

        assertEquals("Test Clinic", response.name());
        assertEquals("https://example.test/logo.png", response.logoUrl());
        assertTrue(response.bookingAvailable());
        assertEquals("", response.message());
        assertEquals(2, response.shifts().size());
        assertEquals(SessionType.MORNING, response.shifts().get(0).name());
    }

    @Test
    void disablesPublicBookingWhenClinicBookingIsDisabled() {
        Clinic clinic = new Clinic();
        clinic.setId(UUID.randomUUID());
        clinic.setBookingEnabled(false);
        ClinicRepository clinicRepository = mock(ClinicRepository.class);
        ClinicSessionRepository sessionRepository = mock(ClinicSessionRepository.class);
        when(clinicRepository.findBySlug("test-clinic")).thenReturn(Optional.of(clinic));
        when(sessionRepository.findPublicSessions(clinic.getId(), LocalDate.of(2026, 11, 29)))
                .thenReturn(List.of());

        var response = new PublicClinicService(
                clinicRepository,
                sessionRepository,
                Clock.fixed(NOW, ZoneId.of("UTC"))
        ).getClinic("test-clinic");

        assertFalse(response.bookingAvailable());
        assertFalse(response.message().isBlank());
        assertNull(response.bookingOpensAt());
    }
}
