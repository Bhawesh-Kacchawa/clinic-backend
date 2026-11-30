package com.example.dentalbackend.service;

import com.example.dentalbackend.dto.CreatePublicBookingRequest;
import com.example.dentalbackend.dto.BookingSessionResponse;
import com.example.dentalbackend.dto.PublicBookingResponse;
import com.example.dentalbackend.dto.PublicBookingStatusResponse;
import com.example.dentalbackend.entity.Booking;
import com.example.dentalbackend.entity.BookingSource;
import com.example.dentalbackend.entity.BookingState;
import com.example.dentalbackend.entity.BookingStatus;
import com.example.dentalbackend.entity.Clinic;
import com.example.dentalbackend.entity.ClinicSession;
import com.example.dentalbackend.entity.SessionType;
import com.example.dentalbackend.exception.BookingClosedException;
import com.example.dentalbackend.exception.BookingUnavailableException;
import com.example.dentalbackend.exception.DuplicateBookingException;
import com.example.dentalbackend.exception.NotFoundException;
import com.example.dentalbackend.exception.SessionFullException;
import com.example.dentalbackend.repository.BookingRepository;
import com.example.dentalbackend.repository.ClinicRepository;
import com.example.dentalbackend.repository.ClinicSessionRepository;
import com.example.dentalbackend.security.TenantContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Locale;
import java.util.UUID;

@Service
public class PublicBookingService {

    private final ClinicSessionRepository clinicSessionRepository;
    private final BookingRepository bookingRepository;
    private final ClinicRepository clinicRepository;
    private final PublicClinicService publicClinicService;
    private final String defaultClinicSlug;
    private final Clock clock;
    private final DailyClinicSessionService dailySessions;

    public PublicBookingService(
            ClinicSessionRepository clinicSessionRepository,
            BookingRepository bookingRepository,
            ClinicRepository clinicRepository,
            PublicClinicService publicClinicService,
            @Value("${demo.clinic.slug:demo-dental}") String defaultClinicSlug,
            Clock clock,
            DailyClinicSessionService dailySessions
    ) {
        this.clinicSessionRepository = clinicSessionRepository;
        this.bookingRepository = bookingRepository;
        this.clinicRepository = clinicRepository;
        this.publicClinicService = publicClinicService;
        this.defaultClinicSlug = defaultClinicSlug;
        this.clock = clock;
        this.dailySessions = dailySessions;
    }

    @Transactional
    public PublicBookingResponse createBooking(CreatePublicBookingRequest request) {
        UUID clinicId = resolveClinicId(request.sessionId());
        try (TenantContext.Scope ignored = TenantContext.use(clinicId)) {
            dailySessions.ensureToday(clinicId);
            ClinicSession session = findSessionForUpdate(request.sessionId());
            ensureClinicAvailable(session.getClinic());
            return createBooking(session, request);
        }
    }

    @Transactional
    public PublicBookingResponse createBookingForClinic(
            String clinicSlug,
            CreatePublicBookingRequest request
    ) {
        var clinic = clinicRepository.findBySlug(clinicSlug)
                .orElseThrow(() -> new NotFoundException("Clinic not found."));
        try (TenantContext.Scope ignored = TenantContext.use(clinic.getId())) {
            dailySessions.ensureToday(clinic.getId());
            ClinicSession session = findSessionForUpdate(request.sessionId());
            ensureClinicAvailable(clinic);
            return createBooking(session, request);
        }
    }

    private void ensureClinicAvailable(Clinic clinic) {
        var availability = publicClinicService.getClinic(clinic);
        if (!availability.bookingAvailable()) {
            throw new BookingUnavailableException(availability.message());
        }
    }

    private PublicBookingResponse createBooking(ClinicSession session, CreatePublicBookingRequest request) {
        Instant now = clock.instant();

        if (session.getBookingStatus() == BookingStatus.SCHEDULED
                && !now.isBefore(session.getBookingOpensAt())) {
            session.setBookingStatus(BookingStatus.OPEN);
        }

        if (ClinicBookingAvailability.statusAt(
                session.getType(),
                session.getDate(),
                session.getBookingStatus(),
                session.isMorningBookingOverride(),
                now
        ) != BookingStatus.OPEN || now.isBefore(session.getBookingOpensAt())) {
            throw new BookingClosedException("Booking is not open for this session.");
        }

        UUID clinicId = TenantContext.requireClinicId();
        if (bookingRepository.countActiveBySessionIdAndClinicId(session.getId(), clinicId)
                >= session.getMaxAppointments()) {
            throw new SessionFullException("This session is full.");
        }

        if (bookingRepository.existsBySession_IdAndSession_Clinic_IdAndPhoneAndStatusNot(
                session.getId(),
                clinicId,
                request.phone(),
                BookingState.CANCELLED
        )) {
            throw new DuplicateBookingException("This phone number already has an active booking in this session.");
        }

        int tokenNo = bookingRepository.findMaxTokenNoBySessionIdAndClinicId(session.getId(), clinicId) + 1;
        Booking booking = new Booking();
        booking.setSession(session);
        booking.setClinic(session.getClinic());
        booking.setTokenNo(tokenNo);
        booking.setQueueOrder(tokenNo * 10);
        booking.setPatientName(request.patientName());
        booking.setPhone(request.phone());
        booking.setAddress(request.address());
        booking.setStatus(BookingState.BOOKED);
        booking.setSource(BookingSource.ONLINE);

        Booking savedBooking = bookingRepository.save(booking);
        return new PublicBookingResponse(
                savedBooking.getId(),
                savedBooking.getTokenNo(),
                new BookingSessionResponse(
                        session.getId(),
                        session.getType(),
                        session.getDate(),
                        session.getStartTime(),
                        session.getEndTime()
                )
        );
    }

    private UUID resolveClinicId(String sessionId) {
        try {
            return clinicSessionRepository.findClinicIdBySessionId(UUID.fromString(sessionId))
                    .orElseThrow(() -> new NotFoundException("Clinic session not found."));
        } catch (IllegalArgumentException ignored) {
            return clinicRepository.findBySlug(defaultClinicSlug)
                    .orElseThrow(() -> new NotFoundException("Clinic not found.")).getId();
        }
    }

    private ClinicSession findSessionForUpdate(String sessionId) {
        UUID clinicId = TenantContext.requireClinicId();
        UUID id;
        try {
            id = UUID.fromString(sessionId);
        } catch (IllegalArgumentException ignored) {
            SessionType type;
            try {
                type = SessionType.valueOf(sessionId.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException exception) {
                throw new NotFoundException("Session must be a session UUID, MORNING, or EVENING.");
            }
            LocalDate today = clock.instant().atZone(ZoneId.of("Asia/Kolkata")).toLocalDate();
            return clinicSessionRepository.findByClinic_IdAndDateAndTypeForUpdate(clinicId, today, type)
                    .orElseThrow(() -> new NotFoundException("Clinic session not found."));
        }
        return clinicSessionRepository.findByIdAndClinic_IdForUpdate(id, clinicId)
                .orElseThrow(() -> new NotFoundException("Clinic session not found."));
    }

    @Transactional(readOnly = true)
    public PublicBookingStatusResponse getBookingStatus(UUID bookingId) {
        UUID clinicId = bookingRepository.findClinicIdByBookingId(bookingId)
                .orElseThrow(() -> new NotFoundException("Booking not found."));
        try (TenantContext.Scope ignored = TenantContext.use(clinicId)) {
            return getBookingStatusForClinic(bookingId);
        }
    }

    private PublicBookingStatusResponse getBookingStatusForClinic(UUID bookingId) {
        UUID clinicId = TenantContext.requireClinicId();
        Booking booking = bookingRepository.findByIdAndSession_Clinic_Id(bookingId, clinicId)
                .orElseThrow(() -> new NotFoundException("Booking not found."));
        ClinicSession session = booking.getSession();
        long patientsAhead = bookingRepository.countPatientsAhead(session.getId(), clinicId, booking.getQueueOrder());
        Integer currentServingToken = bookingRepository
                .findFirstBySession_IdAndSession_Clinic_IdAndStatusOrderByQueueOrderAsc(
                        session.getId(), clinicId, BookingState.SERVING)
                .map(Booking::getTokenNo)
                .orElse(null);
        LocalDateTime estimatedTime = LocalDateTime.of(session.getDate(), session.getStartTime())
                .plusMinutes(patientsAhead * session.getAvgMinutes());

        return new PublicBookingStatusResponse(
                booking.getId(),
                booking.getTokenNo(),
                booking.getStatus(),
                currentServingToken,
                patientsAhead,
                estimatedTime
        );
    }
}
