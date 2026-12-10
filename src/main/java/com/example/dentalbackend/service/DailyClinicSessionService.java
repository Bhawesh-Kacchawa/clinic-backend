package com.example.dentalbackend.service;

import com.example.dentalbackend.entity.BookingStatus;
import com.example.dentalbackend.entity.Clinic;
import com.example.dentalbackend.entity.ClinicSession;
import com.example.dentalbackend.entity.SessionType;
import com.example.dentalbackend.entity.StaffRole;
import com.example.dentalbackend.entity.StaffUser;
import com.example.dentalbackend.exception.NotFoundException;
import com.example.dentalbackend.repository.ClinicRepository;
import com.example.dentalbackend.repository.ClinicSessionRepository;
import com.example.dentalbackend.repository.StaffUserRepository;
import com.example.dentalbackend.security.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Service
public class DailyClinicSessionService {
    private static final Logger log = LoggerFactory.getLogger(DailyClinicSessionService.class);

    private final ClinicRepository clinics;
    private final ClinicSessionRepository sessions;
    private final StaffUserRepository staff;
    private final Clock clock;

    public DailyClinicSessionService(
            ClinicRepository clinics, ClinicSessionRepository sessions, StaffUserRepository staff, Clock clock
    ) {
        this.clinics = clinics;
        this.sessions = sessions;
        this.staff = staff;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void ensureToday(UUID clinicId) {
        TenantContext.verifyClinicId(clinicId);
        Instant now = clock.instant();
        LocalDate today = now.atZone(ClinicBookingAvailability.CLINIC_TIME_ZONE).toLocalDate();
        if (hasSession(clinicId, today, SessionType.MORNING)
                && hasSession(clinicId, today, SessionType.EVENING)) {
            return;
        }

        Clinic clinic = clinics.findByIdForUpdate(clinicId)
                .orElseThrow(() -> new NotFoundException("Clinic not found."));
        boolean morningMissing = !hasSession(clinicId, today, SessionType.MORNING);
        boolean eveningMissing = !hasSession(clinicId, today, SessionType.EVENING);
        if (!morningMissing && !eveningMissing) {
            return;
        }
        StaffUser doctor = staff.findFirstByClinic_IdAndRoleAndActiveTrueOrderByFullNameAscIdAsc(
                clinicId, StaffRole.DOCTOR).orElse(null);
        if (doctor == null) {
            log.warn("Cannot create daily sessions for clinic {}: no active doctor.", clinicId);
            return;
        }
        if (morningMissing) {
            createSession(clinic, doctor, today, SessionType.MORNING, now);
        }
        if (eveningMissing) {
            createSession(clinic, doctor, today, SessionType.EVENING, now);
        }
    }

    private boolean hasSession(UUID clinicId, LocalDate date, SessionType type) {
        return sessions.findByClinic_IdAndDateAndType(clinicId, date, type).isPresent();
    }

    private void createSession(Clinic clinic, StaffUser doctor, LocalDate date, SessionType type, Instant now) {
        ClinicSession session = new ClinicSession();
        session.setClinic(clinic);
        session.setDoctor(doctor);
        session.setDate(date);
        session.setType(type);
        session.setStartTime(type == SessionType.MORNING ? clinic.getMorningStart() : clinic.getEveningStart());
        session.setEndTime(type == SessionType.MORNING ? clinic.getMorningEnd() : clinic.getEveningEnd());
        session.setMaxAppointments(type == SessionType.MORNING
                ? clinic.getMorningMaxPerShift()
                : clinic.getEveningMaxPerShift());
        session.setAvgMinutes(clinic.getAvgMinutesPerPatient());
        Instant opensAt = date.atTime(clinic.getBookingOpenTime())
                .atZone(ClinicBookingAvailability.CLINIC_TIME_ZONE).toInstant();
        session.setBookingOpensAt(opensAt);
        session.setBookingStatus(now.isBefore(opensAt) ? BookingStatus.SCHEDULED : BookingStatus.OPEN);
        sessions.save(session);
    }
}
