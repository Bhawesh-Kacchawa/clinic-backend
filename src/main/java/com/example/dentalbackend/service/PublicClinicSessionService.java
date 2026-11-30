package com.example.dentalbackend.service;

import com.example.dentalbackend.dto.PublicSessionDto;
import com.example.dentalbackend.dto.PublicSessionsResponse;
import com.example.dentalbackend.entity.BookingStatus;
import com.example.dentalbackend.entity.Clinic;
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
import java.util.List;

@Service
public class PublicClinicSessionService {

    private static final ZoneId CLINIC_TIME_ZONE = ZoneId.of("Asia/Kolkata");

    private final ClinicRepository clinicRepository;
    private final ClinicSessionRepository clinicSessionRepository;
    private final Clock clock;
    private final DailyClinicSessionService dailySessions;

    public PublicClinicSessionService(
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
    public PublicSessionsResponse getTodaysSessions(String clinicSlug) {
        Instant serverTime = clock.instant();
        LocalDate today = serverTime.atZone(CLINIC_TIME_ZONE).toLocalDate();

        Clinic clinic = clinicRepository.findBySlug(clinicSlug)
                .orElseThrow(() -> new NotFoundException("Clinic not found."));
        try (TenantContext.Scope ignored = TenantContext.use(clinic.getId())) {
            dailySessions.ensureToday(clinic.getId());
            return getTodaysSessions(today, serverTime);
        }
    }

    private PublicSessionsResponse getTodaysSessions(LocalDate today, Instant serverTime) {
        List<PublicSessionDto> sessions = clinicSessionRepository
                .findPublicSessions(TenantContext.requireClinicId(), today).stream()
                .map(session -> new PublicSessionDto(
                        session.id(),
                        session.type(),
                        session.startTime(),
                        session.endTime(),
                        session.maxAppointments(),
                        session.bookedCount(),
                        effectiveStatus(session, today, serverTime),
                        session.bookingOpensAt(),
                        session.morningBookingOverride()
                ))
                .toList();

        return new PublicSessionsResponse(serverTime, sessions);
    }

    private BookingStatus effectiveStatus(PublicSessionDto session, LocalDate today, Instant now) {
        BookingStatus status = ClinicBookingAvailability.statusAt(
                session.type(), today, session.bookingStatus(), session.morningBookingOverride(), now);
        return status == BookingStatus.SCHEDULED && !now.isBefore(session.bookingOpensAt())
                ? BookingStatus.OPEN : status;
    }
}
