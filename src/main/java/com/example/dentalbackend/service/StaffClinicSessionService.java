package com.example.dentalbackend.service;

import com.example.dentalbackend.dto.CreateClinicSessionRequest;
import com.example.dentalbackend.dto.StaffClinicSessionResponse;
import com.example.dentalbackend.dto.UpdateClinicSessionByTypeRequest;
import com.example.dentalbackend.dto.UpdateClinicSessionRequest;
import com.example.dentalbackend.dto.UpdateClinicSessionStatusRequest.BookingAction;
import com.example.dentalbackend.entity.BookingStatus;
import com.example.dentalbackend.entity.Clinic;
import com.example.dentalbackend.entity.ClinicSession;
import com.example.dentalbackend.entity.SessionType;
import com.example.dentalbackend.entity.StaffRole;
import com.example.dentalbackend.entity.StaffUser;
import com.example.dentalbackend.exception.DuplicateClinicSessionException;
import com.example.dentalbackend.exception.InvalidStaffRequestException;
import com.example.dentalbackend.exception.NotFoundException;
import com.example.dentalbackend.repository.BookingRepository;
import com.example.dentalbackend.repository.ClinicRepository;
import com.example.dentalbackend.repository.ClinicSessionRepository;
import com.example.dentalbackend.repository.StaffUserRepository;
import com.example.dentalbackend.security.StaffPrincipal;
import com.example.dentalbackend.security.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Objects;
import java.util.UUID;

@Service
public class StaffClinicSessionService {

    private final ClinicSessionRepository clinicSessionRepository;
    private final ClinicRepository clinicRepository;
    private final StaffUserRepository staffUserRepository;
    private final BookingRepository bookingRepository;
    private final Clock clock;

    public StaffClinicSessionService(
            ClinicSessionRepository clinicSessionRepository,
            ClinicRepository clinicRepository,
            StaffUserRepository staffUserRepository,
            BookingRepository bookingRepository,
            Clock clock
    ) {
        this.clinicSessionRepository = clinicSessionRepository;
        this.clinicRepository = clinicRepository;
        this.staffUserRepository = staffUserRepository;
        this.bookingRepository = bookingRepository;
        this.clock = clock;
    }

    @Transactional
    public StaffClinicSessionResponse create(
            StaffPrincipal principal,
            CreateClinicSessionRequest request
    ) {
        if (principal.role() != StaffRole.DOCTOR) {
            throw new InvalidStaffRequestException("Only a doctor can create a session.");
        }
        validateTimes(request.startTime(), request.endTime());

        UUID clinicId = TenantContext.requireClinicId();
        Clinic clinic = clinicRepository.findByIdForUpdate(clinicId)
                .orElseThrow(() -> new NotFoundException("Clinic not found."));
        StaffUser doctor = staffUserRepository
                .findByIdAndClinic_IdAndActiveTrue(principal.staffId(), clinicId)
                .filter(user -> user.getRole() == StaffRole.DOCTOR)
                .orElseThrow(() -> new NotFoundException("Active doctor not found in this clinic."));

        if (clinicSessionRepository.findByClinic_IdAndDateAndType(
                clinicId,
                request.date(),
                request.type()
        ).isPresent()) {
            throw new DuplicateClinicSessionException();
        }

        ClinicSession session = new ClinicSession();
        session.setClinic(clinic);
        session.setDoctor(doctor);
        session.setType(request.type());
        session.setDate(request.date());
        session.setStartTime(request.startTime());
        session.setEndTime(request.endTime());
        session.setMaxAppointments(request.maxAppointments());
        session.setAvgMinutes(request.avgMinutes());
        session.setBookingOpensAt(request.bookingOpensAt());
        session.setBookingStatus(
                Instant.now().isBefore(request.bookingOpensAt())
                        ? BookingStatus.SCHEDULED
                        : BookingStatus.OPEN
        );
        applyAsClinicDefaults(session, request.startTime(), request.endTime(), request.maxAppointments(),
                request.avgMinutes(), request.bookingOpensAt());
        return toResponse(clinicSessionRepository.save(session));
    }

    @Transactional
    public StaffClinicSessionResponse updateForClinic(
            UUID clinicId,
            String slug,
            SessionType type,
            UpdateClinicSessionByTypeRequest request
    ) {
        TenantContext.verifyClinicId(clinicId);
        if (request.type() != null && request.type() != type) {
            throw new InvalidStaffRequestException("Session type must match the URL.");
        }
        ClinicSession session = findOwnedSession(request.id(), clinicId);
        if (!session.getClinic().getSlug().equals(slug) || session.getType() != type) {
            throw new NotFoundException("Clinic session not found.");
        }
        return update(clinicId, request.toUpdateRequest());
    }

    @Transactional
    public StaffClinicSessionResponse update(
            UUID clinicId,
            UpdateClinicSessionRequest request
    ) {
        TenantContext.verifyClinicId(clinicId);
        if (request.startTime() == null
                && request.endTime() == null
                && request.maxAppointments() == null
                && request.avgMinutes() == null
                && request.bookingOpensAt() == null) {
            throw new InvalidStaffRequestException("At least one session field must be provided.");
        }

        ClinicSession session = findOwnedSession(request.id(), clinicId);
        var startTime = Objects.requireNonNullElse(request.startTime(), session.getStartTime());
        var endTime = Objects.requireNonNullElse(request.endTime(), session.getEndTime());
        validateTimes(startTime, endTime);

        if (request.maxAppointments() != null
                && request.maxAppointments()
                < bookingRepository.countActiveBySessionIdAndClinicId(session.getId(), clinicId)) {
            throw new InvalidStaffRequestException(
                    "maxAppointments cannot be less than the number of active bookings."
            );
        }

        session.setStartTime(startTime);
        session.setEndTime(endTime);
        if (request.maxAppointments() != null) {
            session.setMaxAppointments(request.maxAppointments());
        }
        if (request.avgMinutes() != null) {
            session.setAvgMinutes(request.avgMinutes());
        }
        if (request.bookingOpensAt() != null) {
            session.setBookingOpensAt(request.bookingOpensAt());
            if (session.getBookingStatus() == BookingStatus.SCHEDULED
                    && !Instant.now().isBefore(request.bookingOpensAt())) {
                session.setBookingStatus(BookingStatus.OPEN);
            }
        }
        applyAsClinicDefaults(session, request.startTime(), request.endTime(), request.maxAppointments(),
                request.avgMinutes(), request.bookingOpensAt());
        return toResponse(clinicSessionRepository.save(session));
    }

    /**
     * A session the clinic sets up from its dashboard becomes the clinic's default for that
     * session type, so the daily sessions generated afterwards use the same timing and capacity.
     */
    private void applyAsClinicDefaults(
            ClinicSession session,
            LocalTime startTime,
            LocalTime endTime,
            Integer maxAppointments,
            Integer avgMinutes,
            Instant bookingOpensAt
    ) {
        Clinic clinic = session.getClinic();
        boolean morning = session.getType() == SessionType.MORNING;
        if (startTime != null || endTime != null) {
            LocalTime start = startTime != null ? startTime : (morning ? clinic.getMorningStart() : clinic.getEveningStart());
            LocalTime end = endTime != null ? endTime : (morning ? clinic.getMorningEnd() : clinic.getEveningEnd());
            if (!start.isBefore(end)) {
                // Only one end was changed and it no longer fits the old default; use the session's valid range.
                start = session.getStartTime();
                end = session.getEndTime();
            }
            if (morning) {
                clinic.setMorningStart(start);
                clinic.setMorningEnd(end);
            } else {
                clinic.setEveningStart(start);
                clinic.setEveningEnd(end);
            }
        }
        if (maxAppointments != null) {
            if (morning) {
                clinic.setMorningMaxPerShift(maxAppointments);
            } else {
                clinic.setEveningMaxPerShift(maxAppointments);
            }
        }
        clinic.setMaxPerShift(Math.max(clinic.getMorningMaxPerShift(), clinic.getEveningMaxPerShift()));
        if (avgMinutes != null) {
            clinic.setAvgMinutesPerPatient(avgMinutes);
        }
        if (bookingOpensAt != null) {
            clinic.setBookingOpenTime(bookingOpensAt
                    .atZone(ClinicBookingAvailability.CLINIC_TIME_ZONE).toLocalTime());
        }
        clinicRepository.save(clinic);
    }

    @Transactional
    public StaffClinicSessionResponse updateStatus(
            UUID clinicId,
            UUID sessionId,
            BookingAction action
    ) {
        TenantContext.verifyClinicId(clinicId);
        ClinicSession session = clinicSessionRepository.findByIdAndClinic_IdForUpdate(sessionId, clinicId)
                .orElseThrow(() -> new NotFoundException("Clinic session not found."));
        return updateStatus(session, action);
    }

    @Transactional
    public StaffClinicSessionResponse updateStatusForToday(
            UUID clinicId,
            String clinicSlug,
            SessionType type,
            BookingAction action
    ) {
        TenantContext.verifyClinicId(clinicId);
        LocalDate today = clock.instant().atZone(ClinicBookingAvailability.CLINIC_TIME_ZONE).toLocalDate();
        ClinicSession session = clinicSessionRepository.findByClinicIdAndSlugAndDateAndTypeForUpdate(
                        clinicId, clinicSlug, today, type
                )
                .orElseThrow(() -> new NotFoundException("Clinic session not found."));
        return updateStatus(session, action);
    }

    private StaffClinicSessionResponse updateStatus(ClinicSession session, BookingAction action) {
        var now = clock.instant().atZone(ClinicBookingAvailability.CLINIC_TIME_ZONE);
        boolean reopeningMorning =
                action == BookingAction.OPEN
                        && session.getType() == SessionType.MORNING
                        && session.getDate().equals(now.toLocalDate())
                        && !now.toLocalTime().isBefore(LocalTime.NOON);
        session.setMorningBookingOverride(reopeningMorning);
        if (reopeningMorning && now.toInstant().isBefore(session.getBookingOpensAt())) {
            session.setBookingOpensAt(now.toInstant());
        }
        session.setBookingStatus(switch (action) {
            case OPEN -> BookingStatus.OPEN;
            case PAUSE -> BookingStatus.PAUSED;
            case CLOSE -> BookingStatus.CLOSED;
        });
        return toResponse(clinicSessionRepository.save(session));
    }

    private ClinicSession findOwnedSession(UUID sessionId, UUID clinicId) {
        return clinicSessionRepository.findByIdAndClinic_Id(sessionId, clinicId)
                .orElseThrow(() -> new NotFoundException("Clinic session not found."));
    }

    private StaffClinicSessionResponse toResponse(ClinicSession session) {
        return new StaffClinicSessionResponse(
                session.getId(),
                session.getDoctor().getId(),
                session.getType(),
                session.getDate(),
                session.getStartTime(),
                session.getEndTime(),
                session.getMaxAppointments(),
                session.getAvgMinutes(),
                session.getBookingOpensAt(),
                session.getBookingStatus()
        );
    }

    private void validateTimes(java.time.LocalTime startTime, java.time.LocalTime endTime) {
        if (!startTime.isBefore(endTime)) {
            throw new InvalidStaffRequestException("startTime must be before endTime.");
        }
    }
}
