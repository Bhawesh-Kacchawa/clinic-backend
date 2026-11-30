package com.example.dentalbackend.service;

import com.example.dentalbackend.dto.PublicSessionDto;
import com.example.dentalbackend.dto.PublicSessionsResponse;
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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PublicClinicSessionServiceTest {

    private static final ZoneId CLINIC_TIME_ZONE = ZoneId.of("Asia/Kolkata");
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 25);

    @Test
    void showsBothSessionsOpenBeforeNoonAndOnlyEveningOpenAtNoon() {
        UUID clinicId = UUID.randomUUID();
        Clinic clinic = new Clinic();
        clinic.setId(clinicId);
        ClinicRepository clinicRepository = mock(ClinicRepository.class);
        ClinicSessionRepository sessionRepository = mock(ClinicSessionRepository.class);
        when(clinicRepository.findBySlug("clinic")).thenReturn(Optional.of(clinic));
        when(sessionRepository.findPublicSessions(clinicId, TODAY)).thenReturn(List.of(
                session(SessionType.MORNING),
                session(SessionType.EVENING)
        ));

        PublicClinicSessionService beforeNoon = new PublicClinicSessionService(
                clinicRepository,
                sessionRepository,
                Clock.fixed(TODAY.atTime(11, 59).atZone(CLINIC_TIME_ZONE).toInstant(), ZoneId.of("UTC")),
                mock(DailyClinicSessionService.class)
        );
        PublicSessionsResponse beforeNoonResponse = beforeNoon.getTodaysSessions("clinic");
        assertEquals(
                List.of(BookingStatus.OPEN, BookingStatus.OPEN),
                beforeNoonResponse.sessions().stream().map(PublicSessionDto::bookingStatus).toList()
        );

        PublicClinicSessionService atNoon = new PublicClinicSessionService(
                clinicRepository,
                sessionRepository,
                Clock.fixed(TODAY.atTime(12, 0).atZone(CLINIC_TIME_ZONE).toInstant(), ZoneId.of("UTC")),
                mock(DailyClinicSessionService.class)
        );
        PublicSessionsResponse atNoonResponse = atNoon.getTodaysSessions("clinic");
        assertEquals(
                List.of(BookingStatus.CLOSED, BookingStatus.OPEN),
                atNoonResponse.sessions().stream().map(PublicSessionDto::bookingStatus).toList()
        );
    }

    @Test
    void showsReopenedMorningSessionAsOpenAfterNoon() {
        UUID clinicId = UUID.randomUUID();
        Clinic clinic = new Clinic();
        clinic.setId(clinicId);
        ClinicRepository clinicRepository = mock(ClinicRepository.class);
        ClinicSessionRepository sessionRepository = mock(ClinicSessionRepository.class);
        when(clinicRepository.findBySlug("clinic")).thenReturn(Optional.of(clinic));
        PublicSessionDto morning = session(SessionType.MORNING);
        when(sessionRepository.findPublicSessions(clinicId, TODAY)).thenReturn(List.of(
                new PublicSessionDto(morning.id(), morning.type(), morning.startTime(), morning.endTime(),
                        morning.maxAppointments(), morning.bookedCount(), morning.bookingStatus(),
                        morning.bookingOpensAt(), true)
        ));
        PublicClinicSessionService service = new PublicClinicSessionService(
                clinicRepository, sessionRepository,
                Clock.fixed(TODAY.atTime(15, 0).atZone(CLINIC_TIME_ZONE).toInstant(), ZoneId.of("UTC")),
                mock(DailyClinicSessionService.class)
        );

        assertEquals(BookingStatus.OPEN, service.getTodaysSessions("clinic").sessions().getFirst().bookingStatus());
    }

    @Test
    void showsScheduledSessionAsOpenOnceItsBookingTimeArrives() {
        UUID clinicId = UUID.randomUUID();
        Clinic clinic = new Clinic();
        clinic.setId(clinicId);
        ClinicRepository clinics = mock(ClinicRepository.class);
        ClinicSessionRepository sessions = mock(ClinicSessionRepository.class);
        when(clinics.findBySlug("clinic")).thenReturn(Optional.of(clinic));
        Instant opening = TODAY.atTime(10, 0).atZone(CLINIC_TIME_ZONE).toInstant();
        when(sessions.findPublicSessions(clinicId, TODAY)).thenReturn(List.of(
                new PublicSessionDto(UUID.randomUUID(), SessionType.EVENING, LocalTime.of(17, 0),
                        LocalTime.of(21, 0), 20, 0, BookingStatus.SCHEDULED, opening, false)));

        var before = new PublicClinicSessionService(clinics, sessions,
                Clock.fixed(opening.minusSeconds(1), ZoneId.of("UTC")), mock(DailyClinicSessionService.class));
        var atOpening = new PublicClinicSessionService(clinics, sessions,
                Clock.fixed(opening, ZoneId.of("UTC")), mock(DailyClinicSessionService.class));
        assertEquals(BookingStatus.SCHEDULED, before.getTodaysSessions("clinic").sessions().getFirst().bookingStatus());
        assertEquals(BookingStatus.OPEN, atOpening.getTodaysSessions("clinic").sessions().getFirst().bookingStatus());
    }

    private PublicSessionDto session(SessionType type) {
        return new PublicSessionDto(
                UUID.randomUUID(),
                type,
                LocalTime.of(9, 0),
                LocalTime.of(13, 0),
                10,
                0,
                BookingStatus.OPEN,
                Instant.EPOCH,
                false
        );
    }
}
