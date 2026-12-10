package com.example.dentalbackend.service;

import com.example.dentalbackend.entity.BookingStatus;
import com.example.dentalbackend.entity.Clinic;
import com.example.dentalbackend.entity.ClinicSession;
import com.example.dentalbackend.entity.SessionType;
import com.example.dentalbackend.entity.StaffRole;
import com.example.dentalbackend.entity.StaffUser;
import com.example.dentalbackend.repository.ClinicRepository;
import com.example.dentalbackend.repository.ClinicSessionRepository;
import com.example.dentalbackend.repository.StaffUserRepository;
import com.example.dentalbackend.security.TenantContext;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DailyClinicSessionServiceTest {
    private static final Instant NOW = Instant.parse("2026-11-29T04:30:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 29);

    @Test
    void createsMissingSessionsFromTheCorrectClinicAndPreservesExistingOnes() {
        Clinic clinic = new Clinic();
        clinic.setId(UUID.randomUUID());
        clinic.setMorningStart(LocalTime.of(8, 30));
        clinic.setMorningEnd(LocalTime.of(11, 0));
        clinic.setEveningStart(LocalTime.of(18, 0));
        clinic.setEveningEnd(LocalTime.of(20, 0));
        clinic.setMaxPerShift(7);
        clinic.setEveningMaxPerShift(7);
        clinic.setAvgMinutesPerPatient(12);
        clinic.setBookingOpenTime(LocalTime.of(11, 0));
        StaffUser doctor = new StaffUser();
        doctor.setClinic(clinic);
        ClinicRepository clinics = mock(ClinicRepository.class);
        ClinicSessionRepository sessions = mock(ClinicSessionRepository.class);
        StaffUserRepository staff = mock(StaffUserRepository.class);
        List<ClinicSession> saved = new ArrayList<>();
        when(clinics.findByIdForUpdate(clinic.getId())).thenReturn(Optional.of(clinic));
        when(staff.findFirstByClinic_IdAndRoleAndActiveTrueOrderByFullNameAscIdAsc(clinic.getId(), StaffRole.DOCTOR))
                .thenReturn(Optional.of(doctor));
        when(sessions.findByClinic_IdAndDateAndType(any(), any(), any())).thenAnswer(invocation ->
                saved.stream().filter(session -> session.getClinic().getId().equals(invocation.getArgument(0))
                                && session.getDate().equals(invocation.getArgument(1))
                                && session.getType() == invocation.getArgument(2))
                        .findFirst());
        when(sessions.save(any(ClinicSession.class))).thenAnswer(invocation -> {
            ClinicSession session = invocation.getArgument(0);
            saved.add(session);
            return session;
        });
        DailyClinicSessionService service = new DailyClinicSessionService(
                clinics, sessions, staff, Clock.fixed(NOW, ZoneOffset.UTC));

        try (TenantContext.Scope ignored = TenantContext.use(clinic.getId())) {
            service.ensureToday(clinic.getId());
            assertEquals(2, saved.size());
            ClinicSession morning = saved.get(0);
            ClinicSession evening = saved.get(1);
            assertSame(clinic, morning.getClinic());
            assertSame(doctor, evening.getDoctor());
            assertEquals(TODAY, morning.getDate());
            assertEquals(SessionType.MORNING, morning.getType());
            assertEquals(LocalTime.of(8, 30), morning.getStartTime());
            assertEquals(LocalTime.of(11, 0), morning.getEndTime());
            assertEquals(SessionType.EVENING, evening.getType());
            assertEquals(LocalTime.of(18, 0), evening.getStartTime());
            assertEquals(LocalTime.of(20, 0), evening.getEndTime());
            assertEquals(7, evening.getMaxAppointments());
            assertEquals(12, evening.getAvgMinutes());
            assertEquals(Instant.parse("2026-11-29T05:30:00Z"), evening.getBookingOpensAt());
            assertEquals(BookingStatus.SCHEDULED, evening.getBookingStatus());
            morning.setBookingStatus(BookingStatus.CLOSED);
            service.ensureToday(clinic.getId());
            assertEquals(2, saved.size());
            assertEquals(BookingStatus.CLOSED, morning.getBookingStatus());
            DailyClinicSessionService nextDay = new DailyClinicSessionService(
                    clinics, sessions, staff, Clock.fixed(NOW.plusSeconds(86400), ZoneOffset.UTC));
            nextDay.ensureToday(clinic.getId());
            assertEquals(4, saved.size());
            assertEquals(TODAY.plusDays(1), saved.get(2).getDate());
            assertEquals(BookingStatus.CLOSED, morning.getBookingStatus());
        }
    }

    @Test
    void createsOnlyTheMissingShiftWithoutReopeningTheExistingOne() {
        Clinic clinic = new Clinic();
        clinic.setId(UUID.randomUUID());
        StaffUser doctor = new StaffUser();
        doctor.setClinic(clinic);
        ClinicSession morning = new ClinicSession();
        morning.setBookingStatus(BookingStatus.PAUSED);
        ClinicRepository clinics = mock(ClinicRepository.class);
        ClinicSessionRepository sessions = mock(ClinicSessionRepository.class);
        StaffUserRepository staff = mock(StaffUserRepository.class);
        when(clinics.findByIdForUpdate(clinic.getId())).thenReturn(Optional.of(clinic));
        when(sessions.findByClinic_IdAndDateAndType(clinic.getId(), TODAY, SessionType.MORNING))
                .thenReturn(Optional.of(morning));
        when(staff.findFirstByClinic_IdAndRoleAndActiveTrueOrderByFullNameAscIdAsc(clinic.getId(), StaffRole.DOCTOR))
                .thenReturn(Optional.of(doctor));
        DailyClinicSessionService service = new DailyClinicSessionService(
                clinics, sessions, staff, Clock.fixed(NOW, ZoneOffset.UTC));

        try (TenantContext.Scope ignored = TenantContext.use(clinic.getId())) {
            service.ensureToday(clinic.getId());
        }
        org.mockito.ArgumentCaptor<ClinicSession> captured = org.mockito.ArgumentCaptor.forClass(ClinicSession.class);
        verify(sessions).save(captured.capture());
        assertEquals(SessionType.EVENING, captured.getValue().getType());
        assertEquals(BookingStatus.OPEN, captured.getValue().getBookingStatus());
        assertEquals(BookingStatus.PAUSED, morning.getBookingStatus());
    }

    @Test
    void doesNotCreateSessionsWithoutAnActiveDoctor() {
        Clinic clinic = new Clinic();
        clinic.setId(UUID.randomUUID());
        ClinicRepository clinics = mock(ClinicRepository.class);
        ClinicSessionRepository sessions = mock(ClinicSessionRepository.class);
        StaffUserRepository staff = mock(StaffUserRepository.class);
        when(clinics.findByIdForUpdate(clinic.getId())).thenReturn(Optional.of(clinic));
        DailyClinicSessionService service = new DailyClinicSessionService(
                clinics, sessions, staff, Clock.fixed(NOW, ZoneOffset.UTC));

        try (TenantContext.Scope ignored = TenantContext.use(clinic.getId())) {
            service.ensureToday(clinic.getId());
        }
        verify(sessions, never()).save(any(ClinicSession.class));
    }
}
