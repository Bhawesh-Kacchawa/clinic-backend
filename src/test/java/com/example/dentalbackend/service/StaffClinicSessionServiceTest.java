package com.example.dentalbackend.service;

import com.example.dentalbackend.dto.UpdateClinicSessionByTypeRequest;
import com.example.dentalbackend.dto.UpdateClinicSessionStatusRequest.BookingAction;
import com.example.dentalbackend.entity.BookingStatus;
import com.example.dentalbackend.entity.Clinic;
import com.example.dentalbackend.entity.ClinicSession;
import com.example.dentalbackend.entity.SessionType;
import com.example.dentalbackend.entity.StaffUser;
import com.example.dentalbackend.exception.InvalidStaffRequestException;
import com.example.dentalbackend.exception.NotFoundException;
import com.example.dentalbackend.repository.BookingRepository;
import com.example.dentalbackend.repository.ClinicRepository;
import com.example.dentalbackend.repository.ClinicSessionRepository;
import com.example.dentalbackend.repository.StaffUserRepository;
import com.example.dentalbackend.security.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class StaffClinicSessionServiceTest {

    private TenantContext.Scope tenantScope;

    @AfterEach
    void clearTenant() {
        if (tenantScope != null) {
            tenantScope.close();
        }
    }

    @Test
    void opensTodaysMorningAfterNoonAndClearsOverrideOnPause() {
        UUID clinicId = UUID.randomUUID();
        tenantScope = TenantContext.use(clinicId);
        LocalDate date = LocalDate.of(2026, 11, 25);
        ClinicSession session = new ClinicSession();
        session.setId(UUID.randomUUID());
        session.setDoctor(new StaffUser());
        session.setDate(date);
        session.setType(SessionType.MORNING);
        session.setBookingStatus(BookingStatus.OPEN);
        session.setBookingOpensAt(Instant.parse("2026-11-25T07:30:00Z"));
        ClinicSessionRepository repository = mock(ClinicSessionRepository.class);
        when(repository.findByClinicIdAndSlugAndDateAndTypeForUpdate(clinicId, "clinic", date, SessionType.MORNING))
                .thenReturn(Optional.of(session));
        when(repository.save(any(ClinicSession.class))).thenAnswer(invocation -> invocation.getArgument(0));
        StaffClinicSessionService service = service(repository, Instant.parse("2026-11-25T06:30:00Z"));

        assertEquals(BookingStatus.OPEN,
                service.updateStatusForToday(clinicId, "clinic", SessionType.MORNING, BookingAction.OPEN).bookingStatus());
        assertTrue(session.isMorningBookingOverride());
        assertEquals(Instant.parse("2026-11-25T06:30:00Z"), session.getBookingOpensAt());
        assertEquals(BookingStatus.PAUSED,
                service.updateStatusForToday(clinicId, "clinic", SessionType.MORNING, BookingAction.PAUSE).bookingStatus());
        assertFalse(session.isMorningBookingOverride());
        assertThrows(NotFoundException.class,
                () -> service.updateStatusForToday(UUID.randomUUID(), "clinic", SessionType.MORNING, BookingAction.OPEN));
    }

    @Test
    void openingBeforeNoonDoesNotOverrideAutomaticCutoff() {
        UUID clinicId = UUID.randomUUID();
        tenantScope = TenantContext.use(clinicId);
        UUID sessionId = UUID.randomUUID();
        ClinicSession session = new ClinicSession();
        session.setDoctor(new StaffUser());
        session.setDate(LocalDate.of(2026, 11, 25));
        session.setType(SessionType.MORNING);
        session.setBookingOpensAt(Instant.EPOCH);
        ClinicSessionRepository repository = mock(ClinicSessionRepository.class);
        when(repository.findByIdAndClinic_IdForUpdate(sessionId, clinicId)).thenReturn(Optional.of(session));
        when(repository.save(any(ClinicSession.class))).thenAnswer(invocation -> invocation.getArgument(0));
        StaffClinicSessionService service = service(repository, Instant.parse("2026-11-25T06:29:59Z"));

        service.updateStatus(clinicId, sessionId, BookingAction.OPEN);
        assertFalse(session.isMorningBookingOverride());
        StaffClinicSessionService afternoonService = service(repository, Instant.parse("2026-11-25T06:30:00Z"));
        afternoonService.updateStatus(clinicId, sessionId, BookingAction.OPEN);
        assertTrue(session.isMorningBookingOverride());
        afternoonService.updateStatus(clinicId, sessionId, BookingAction.CLOSE);
        assertEquals(BookingStatus.CLOSED, session.getBookingStatus());
        assertFalse(session.isMorningBookingOverride());
    }

    @Test
    void updateBySlugChecksOwnershipTypeAndAppliesChanges() {
        UUID clinicId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        tenantScope = TenantContext.use(clinicId);
        Clinic clinic = new Clinic();
        clinic.setId(clinicId);
        clinic.setSlug("demo-dental");
        ClinicSession session = new ClinicSession();
        session.setId(sessionId);
        session.setClinic(clinic);
        session.setDoctor(new StaffUser());
        session.setType(SessionType.EVENING);
        session.setStartTime(LocalTime.of(11, 30));
        session.setEndTime(LocalTime.of(15, 30));
        session.setAvgMinutes(15);
        ClinicSessionRepository repository = mock(ClinicSessionRepository.class);
        when(repository.findByIdAndClinic_Id(sessionId, clinicId)).thenReturn(Optional.of(session));
        when(repository.save(any(ClinicSession.class))).thenAnswer(invocation -> invocation.getArgument(0));
        StaffClinicSessionService service = service(repository, Instant.now());
        UpdateClinicSessionByTypeRequest request = new UpdateClinicSessionByTypeRequest(
                sessionId, SessionType.EVENING, LocalTime.of(17, 0), LocalTime.of(21, 0),
                null, null, null);

        assertThrows(NotFoundException.class,
                () -> service.updateForClinic(clinicId, "another-clinic", SessionType.EVENING, request));
        assertThrows(InvalidStaffRequestException.class,
                () -> service.updateForClinic(clinicId, "demo-dental", SessionType.MORNING, request));
        UpdateClinicSessionByTypeRequest wrongType = new UpdateClinicSessionByTypeRequest(
                sessionId, SessionType.MORNING, LocalTime.of(17, 0), LocalTime.of(21, 0), null, null, null);
        assertThrows(NotFoundException.class,
                () -> service.updateForClinic(clinicId, "demo-dental", SessionType.MORNING, wrongType));
        UpdateClinicSessionByTypeRequest foreign = new UpdateClinicSessionByTypeRequest(
                UUID.randomUUID(), SessionType.EVENING, LocalTime.of(17, 0), LocalTime.of(21, 0), null, null, null);
        assertThrows(NotFoundException.class,
                () -> service.updateForClinic(clinicId, "demo-dental", SessionType.EVENING, foreign));

        var response = service.updateForClinic(clinicId, "demo-dental", SessionType.EVENING, request);
        assertEquals(LocalTime.of(17, 0), response.startTime());
        assertEquals(LocalTime.of(21, 0), response.endTime());
        assertEquals(15, response.avgMinutes());
    }

    @Test
    void dashboardSessionChangesBecomeClinicDefaults() {
        UUID clinicId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        tenantScope = TenantContext.use(clinicId);
        Clinic clinic = new Clinic();
        clinic.setId(clinicId);
        clinic.setSlug("demo-dental");
        clinic.setEveningMaxPerShift(20);
        ClinicSession session = new ClinicSession();
        session.setId(sessionId);
        session.setClinic(clinic);
        session.setDoctor(new StaffUser());
        session.setType(SessionType.EVENING);
        session.setStartTime(LocalTime.of(17, 0));
        session.setEndTime(LocalTime.of(21, 0));
        session.setMaxAppointments(20);
        session.setAvgMinutes(15);
        ClinicSessionRepository repository = mock(ClinicSessionRepository.class);
        when(repository.findByIdAndClinic_Id(sessionId, clinicId)).thenReturn(Optional.of(session));
        when(repository.save(any(ClinicSession.class))).thenAnswer(invocation -> invocation.getArgument(0));
        StaffClinicSessionService service = service(repository, Instant.now());

        service.updateForClinic(clinicId, "demo-dental", SessionType.EVENING, new UpdateClinicSessionByTypeRequest(
                sessionId, SessionType.EVENING, LocalTime.of(16, 0), LocalTime.of(20, 30), 35, null,
                Instant.parse("2026-11-25T02:30:00Z")));

        assertEquals(LocalTime.of(16, 0), clinic.getEveningStart());
        assertEquals(LocalTime.of(20, 30), clinic.getEveningEnd());
        assertEquals(35, clinic.getEveningMaxPerShift());
        assertEquals(LocalTime.of(8, 0), clinic.getBookingOpenTime());
        assertEquals(LocalTime.of(9, 0), clinic.getMorningStart());
        assertEquals(20, clinic.getMorningMaxPerShift());
        assertEquals(15, clinic.getAvgMinutesPerPatient());
    }

    private StaffClinicSessionService service(ClinicSessionRepository repository, Instant now) {
        return new StaffClinicSessionService(
                repository,
                mock(ClinicRepository.class),
                mock(StaffUserRepository.class),
                mock(BookingRepository.class),
                Clock.fixed(now, ZoneOffset.UTC)
        );
    }
}
