package com.example.dentalbackend.service;

import com.example.dentalbackend.dto.ClinicShiftResponse;
import com.example.dentalbackend.dto.PublicClinicResponse;
import com.example.dentalbackend.dto.PublicSessionDto;
import com.example.dentalbackend.entity.BookingStatus;
import com.example.dentalbackend.entity.Clinic;
import com.example.dentalbackend.entity.ClinicStatus;
import com.example.dentalbackend.entity.SessionType;
import com.example.dentalbackend.exception.NotFoundException;
import com.example.dentalbackend.repository.ClinicRepository;
import com.example.dentalbackend.repository.ClinicSessionRepository;
import com.example.dentalbackend.security.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

@Service
public class PublicClinicService {

    private static final ZoneId CLINIC_TIME_ZONE = ZoneId.of("Asia/Kolkata");
    private static final String UNAVAILABLE_MESSAGE = "Booking is temporarily unavailable";
    private static final String CLOSED_MESSAGE = "Bookings are closed for today";
    private static final DateTimeFormatter OPENING_TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.US);

    private final ClinicRepository clinicRepository;
    private final ClinicSessionRepository clinicSessionRepository;
    private final Clock clock;
    private final DailyClinicSessionService dailySessions;

    public PublicClinicService(
            ClinicRepository clinicRepository,
            ClinicSessionRepository clinicSessionRepository,
            Clock clock,
            DailyClinicSessionService dailySessions
    ) {
        this.clinicRepository = clinicRepository;
        this.clinicSessionRepository = clinicSessionRepository;
        this.clock = clock;
        this.dailySessions = dailySessions;
    }

    @Transactional
    public PublicClinicResponse getClinic(String slug) {
        Clinic clinic = clinicRepository.findBySlug(slug)
                .orElseThrow(() -> new NotFoundException("Clinic not found."));
        try (TenantContext.Scope ignored = TenantContext.use(clinic.getId())) {
            dailySessions.ensureToday(clinic.getId());
            return getClinic(clinic);
        }
    }

    PublicClinicResponse getClinic(Clinic clinic) {
        Instant now = clock.instant();
        LocalDate today = now.atZone(CLINIC_TIME_ZONE).toLocalDate();
        List<PublicSessionDto> sessions =
                clinicSessionRepository.findPublicSessions(TenantContext.requireClinicId(), today);

        boolean planActive = clinic.getPlanExpiryDate() == null
                || !clinic.getPlanExpiryDate().isBefore(today);
        boolean clinicAcceptsBookings = ClinicStatus.ACTIVE.name().equals(clinic.getStatus())
                && clinic.isBookingEnabled()
                && planActive;
        boolean bookingAvailable = clinicAcceptsBookings && sessions.stream().anyMatch(session ->
                canOpen(session, today, now) && !now.isBefore(session.bookingOpensAt()));
        Instant bookingOpensAt = !clinicAcceptsBookings || bookingAvailable ? null : sessions.stream()
                .filter(session -> session.bookingOpensAt().isAfter(now))
                .filter(session -> canOpen(session, today, session.bookingOpensAt()))
                .map(PublicSessionDto::bookingOpensAt)
                .min(Instant::compareTo)
                .orElse(null);
        String message = bookingAvailable ? ""
                : !clinicAcceptsBookings ? UNAVAILABLE_MESSAGE
                : bookingOpensAt != null
                ? "Bookings open at " + OPENING_TIME.format(bookingOpensAt.atZone(CLINIC_TIME_ZONE))
                : CLOSED_MESSAGE;

        return new PublicClinicResponse(
                clinic.getName(),
                clinic.getLogoUrl(),
                clinic.getPhone(),
                clinic.getAddress(),
                bookingAvailable,
                message,
                bookingOpensAt,
                List.of(
                        new ClinicShiftResponse(SessionType.MORNING, clinic.getMorningStart(), clinic.getMorningEnd()),
                        new ClinicShiftResponse(SessionType.EVENING, clinic.getEveningStart(), clinic.getEveningEnd())
                )
        );
    }

    private boolean canOpen(PublicSessionDto session, LocalDate today, Instant time) {
        BookingStatus status = ClinicBookingAvailability.statusAt(
                session.type(),
                today,
                session.bookingStatus(),
                session.morningBookingOverride(),
                time
        );
        return (status == BookingStatus.OPEN || status == BookingStatus.SCHEDULED)
                && session.bookedCount() < session.maxAppointments();
    }
}
