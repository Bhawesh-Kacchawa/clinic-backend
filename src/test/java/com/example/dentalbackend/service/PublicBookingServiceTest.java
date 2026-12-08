package com.example.dentalbackend.service;

import com.example.dentalbackend.dto.CreatePublicBookingRequest;
import com.example.dentalbackend.dto.PublicClinicResponse;
import com.example.dentalbackend.entity.Booking;
import com.example.dentalbackend.entity.BookingStatus;
import com.example.dentalbackend.entity.Clinic;
import com.example.dentalbackend.entity.ClinicSession;
import com.example.dentalbackend.entity.SessionType;
import com.example.dentalbackend.exception.BookingClosedException;
import com.example.dentalbackend.exception.SessionFullException;
import com.example.dentalbackend.repository.BookingRepository;
import com.example.dentalbackend.repository.ClinicRepository;
import com.example.dentalbackend.repository.ClinicSessionRepository;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PublicBookingServiceTest {

    @Test
    void rejectsMorningBookingsAtNoonEvenWhenSessionStatusIsOpen() {
        Instant noonInIndia = Instant.parse("2026-11-25T06:30:00Z");
        UUID sessionId = UUID.randomUUID();
        ClinicSession session = new ClinicSession();
        Clinic clinic = new Clinic();
        clinic.setId(UUID.randomUUID());
        session.setClinic(clinic);
        session.setType(SessionType.MORNING);
        session.setDate(LocalDate.of(2026, 11, 25));
        session.setBookingStatus(BookingStatus.OPEN);
        session.setBookingOpensAt(Instant.EPOCH);

        ClinicSessionRepository sessionRepository = mock(ClinicSessionRepository.class);
        BookingRepository bookingRepository = mock(BookingRepository.class);
        when(sessionRepository.findClinicIdBySessionId(sessionId)).thenReturn(Optional.of(clinic.getId()));
        when(sessionRepository.findByIdAndClinic_IdForUpdate(sessionId, clinic.getId()))
                .thenReturn(Optional.of(session));
        PublicClinicService publicClinicService = availableClinic(clinic);
        PublicBookingService service = new PublicBookingService(
                sessionRepository,
                bookingRepository,
                mock(ClinicRepository.class),
                publicClinicService,
                "clinic",
                Clock.fixed(noonInIndia, ZoneId.of("UTC")), mock(DailyClinicSessionService.class)
        );

        assertThrows(
                BookingClosedException.class,
                () -> service.createBooking(new CreatePublicBookingRequest(
                        sessionId.toString(),
                        "Patient",
                        "5550000000",
                        null
                ))
        );
        verifyNoInteractions(bookingRepository);
    }

    @Test
    void reopenedMorningAcceptsBookingsUntilFullAndExpiresNextDay() {
        UUID sessionId = UUID.randomUUID();
        ClinicSession session = new ClinicSession();
        Clinic clinic = new Clinic();
        clinic.setId(UUID.randomUUID());
        session.setClinic(clinic);
        session.setId(sessionId);
        session.setType(SessionType.MORNING);
        session.setDate(LocalDate.of(2026, 11, 25));
        session.setBookingStatus(BookingStatus.OPEN);
        session.setBookingOpensAt(Instant.EPOCH);
        session.setMorningBookingOverride(true);
        session.setMaxAppointments(1);

        ClinicSessionRepository sessionRepository = mock(ClinicSessionRepository.class);
        BookingRepository bookingRepository = mock(BookingRepository.class);
        when(sessionRepository.findClinicIdBySessionId(sessionId)).thenReturn(Optional.of(clinic.getId()));
        when(sessionRepository.findByIdAndClinic_IdForUpdate(sessionId, clinic.getId()))
                .thenReturn(Optional.of(session));
        when(bookingRepository.save(any(Booking.class))).thenAnswer(invocation -> invocation.getArgument(0));
        PublicClinicService publicClinicService = availableClinic(clinic);
        CreatePublicBookingRequest request = new CreatePublicBookingRequest(
                sessionId.toString(), "Patient", "5550000000", null
        );
        PublicBookingService service = new PublicBookingService(
                sessionRepository, bookingRepository, mock(ClinicRepository.class), publicClinicService, "clinic",
                Clock.fixed(Instant.parse("2026-11-25T06:30:00Z"), ZoneId.of("UTC")),
                mock(DailyClinicSessionService.class)
        );

        assertEquals(1, service.createBooking(request).tokenNo());
        when(bookingRepository.countActiveBySessionIdAndClinicId(sessionId, clinic.getId())).thenReturn(1L);
        assertThrows(SessionFullException.class, () -> service.createBooking(request));

        PublicBookingService nextDay = new PublicBookingService(
                sessionRepository, bookingRepository, mock(ClinicRepository.class), publicClinicService, "clinic",
                Clock.fixed(Instant.parse("2026-11-25T18:30:00Z"), ZoneId.of("UTC")),
                mock(DailyClinicSessionService.class)
        );
        assertThrows(BookingClosedException.class, () -> nextDay.createBooking(request));
    }

    private PublicClinicService availableClinic(Clinic clinic) {
        PublicClinicService service = mock(PublicClinicService.class);
        PublicClinicResponse response = mock(PublicClinicResponse.class);
        when(response.bookingAvailable()).thenReturn(true);
        when(service.getClinic(clinic)).thenReturn(response);
        return service;
    }
}
