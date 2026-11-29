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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

@Service
public class PublicClinicService {

    private static final ZoneId CLINIC_TIME_ZONE = ZoneId.of("Asia/Kolkata");
    private static final String UNAVAILABLE_MESSAGE = "Online booking is currently unavailable.";

    private final ClinicRepository clinicRepository;
    private final ClinicSessionRepository clinicSessionRepository;
    private final Clock clock;

    public PublicClinicService(
            ClinicRepository clinicRepository,
            ClinicSessionRepository clinicSessionRepository,
            Clock clock
    ) {
        this.clinicRepository = clinicRepository;
        this.clinicSessionRepository = clinicSessionRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PublicClinicResponse getClinic(String slug) {
        Clinic clinic = clinicRepository.findBySlug(slug)
                .orElseThrow(() -> new NotFoundException("Clinic not found."));
        Instant now = clock.instant();
        LocalDate today = now.atZone(CLINIC_TIME_ZONE).toLocalDate();
        List<PublicSessionDto> sessions = clinicSessionRepository.findPublicSessions(clinic.getId(), today);

        boolean planActive = clinic.getPlanExpiryDate() == null
                || !clinic.getPlanExpiryDate().isBefore(today);
        boolean clinicAcceptsBookings = ClinicStatus.ACTIVE.name().equals(clinic.getStatus())
                && clinic.isBookingEnabled()
                && planActive;
        boolean bookingAvailable = clinicAcceptsBookings && sessions.stream().anyMatch(session ->
                ClinicBookingAvailability.statusAt(
                        session.type(),
                        today,
                        session.bookingStatus(),
                        session.morningBookingOverride(),
                        now
                ) == BookingStatus.OPEN
                        && !now.isBefore(session.bookingOpensAt())
                        && session.bookedCount() < session.maxAppointments());
        Instant bookingOpensAt = bookingAvailable ? null : sessions.stream()
                .map(PublicSessionDto::bookingOpensAt)
                .filter(openAt -> openAt.isAfter(now))
                .min(Instant::compareTo)
                .orElse(null);

        return new PublicClinicResponse(
                clinic.getName(),
                clinic.getLogoUrl(),
                clinic.getPhone(),
                clinic.getAddress(),
                bookingAvailable,
                bookingAvailable ? "" : UNAVAILABLE_MESSAGE,
                bookingOpensAt,
                List.of(
                        new ClinicShiftResponse(SessionType.MORNING, clinic.getMorningStart(), clinic.getMorningEnd()),
                        new ClinicShiftResponse(SessionType.EVENING, clinic.getEveningStart(), clinic.getEveningEnd())
                )
        );
    }
}
