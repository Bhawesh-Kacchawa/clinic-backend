package com.example.dentalbackend.service;

import com.example.dentalbackend.dto.AdminClinicResponse;
import com.example.dentalbackend.dto.AdminClinicSessionRequest;
import com.example.dentalbackend.entity.SessionType;
import java.util.EnumSet;
import java.util.Set;
import com.example.dentalbackend.dto.AdminDoctorResponse;
import com.example.dentalbackend.dto.CreateAdminClinicRequest;
import com.example.dentalbackend.dto.UpdateAdminDoctorRequest;
import com.example.dentalbackend.dto.UpdateClinicContactRequest;
import com.example.dentalbackend.dto.UpdateClinicPlanRequest;
import com.example.dentalbackend.dto.UpdateClinicStatusRequest;
import com.example.dentalbackend.entity.Clinic;
import com.example.dentalbackend.entity.ClinicStatus;
import com.example.dentalbackend.entity.StaffRole;
import com.example.dentalbackend.entity.StaffUser;
import com.example.dentalbackend.exception.InvalidStaffRequestException;
import com.example.dentalbackend.exception.NotFoundException;
import com.example.dentalbackend.repository.BookingRepository;
import com.example.dentalbackend.repository.ClinicRepository;
import com.example.dentalbackend.repository.StaffUserRepository;
import com.example.dentalbackend.security.TenantContext;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class AdminClinicService {

    private static final ZoneId CLINIC_TIME_ZONE = ZoneId.of("Asia/Kolkata");

    private final ClinicRepository clinicRepository;
    private final StaffUserRepository staffUserRepository;
    private final BookingRepository bookingRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    public AdminClinicService(
            ClinicRepository clinicRepository,
            StaffUserRepository staffUserRepository,
            BookingRepository bookingRepository,
            PasswordEncoder passwordEncoder,
            Clock clock
    ) {
        this.clinicRepository = clinicRepository;
        this.staffUserRepository = staffUserRepository;
        this.bookingRepository = bookingRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<AdminClinicResponse> getClinics() {
        LocalDate monthStart = clock.instant().atZone(CLINIC_TIME_ZONE).toLocalDate().withDayOfMonth(1);
        LocalDate nextMonthStart = monthStart.plusMonths(1);
        return clinicRepository.findAll().stream()
                .map(clinic -> {
                    try (TenantContext.Scope ignored = TenantContext.use(clinic.getId())) {
                        return toResponse(
                                clinic,
                                bookingRepository
                                        .countBySession_Clinic_IdAndSession_DateGreaterThanEqualAndSession_DateLessThan(
                                                TenantContext.requireClinicId(),
                                                monthStart,
                                                nextMonthStart
                                        )
                        );
                    }
                })
                .toList();
    }

    @Transactional
    public AdminClinicResponse createClinic(CreateAdminClinicRequest request) {
        String slug = request.slug().trim();
        String email = request.doctorEmail().trim().toLowerCase(Locale.ROOT);
        if (clinicRepository.existsBySlug(slug)) {
            throw new InvalidStaffRequestException("A clinic with this slug already exists.");
        }
        if (staffUserRepository.existsByEmailIgnoreCase(email)) {
            throw new InvalidStaffRequestException("A staff account with this email already exists.");
        }
        Clinic clinic = new Clinic();
        clinic.setName(request.name().trim());
        clinic.setAddress(trimToNull(request.address()));
        clinic.setPhone(trimToNull(request.phone()));
        clinic.setSlug(slug);
        clinic.setPlan(request.plan().trim());
        clinic.setPlanExpiryDate(request.planExpiryDate());
        clinic.setStatus(ClinicStatus.ACTIVE.name());
        applySessionDefaults(clinic, request);
        try {
            clinic = clinicRepository.saveAndFlush(clinic);
        } catch (DataIntegrityViolationException exception) {
            if (exception.getCause() instanceof org.hibernate.exception.ConstraintViolationException violation
                    && "uk_clinic_slug".equals(violation.getConstraintName())) {
                throw new InvalidStaffRequestException("A clinic with this slug already exists.");
            }
            throw exception;
        }

        try (TenantContext.Scope ignored = TenantContext.use(clinic.getId())) {
            StaffUser doctor = new StaffUser();
            doctor.setClinic(clinic);
            doctor.setFullName(request.doctorName().trim());
            doctor.setEmail(email);
            doctor.setPasswordHash(passwordEncoder.encode(request.tempPassword()));
            doctor.setRole(StaffRole.DOCTOR);
            staffUserRepository.save(doctor);
        }
        return toResponse(clinic, 0);
    }

    @Transactional
    public AdminClinicResponse updateStatus(UUID clinicId, UpdateClinicStatusRequest request) {
        if (request.status() == ClinicStatus.EXPIRED) {
            throw new InvalidStaffRequestException("Status must be ACTIVE or SUSPENDED.");
        }
        try (TenantContext.Scope ignored = TenantContext.use(clinicId)) {
            Clinic clinic = findClinic();
            clinic.setStatus(request.status().name());
            return toResponse(clinicRepository.save(clinic), appointmentsThisMonth());
        }
    }

    @Transactional
    public AdminClinicResponse updatePlan(UUID clinicId, UpdateClinicPlanRequest request) {
        try (TenantContext.Scope ignored = TenantContext.use(clinicId)) {
            Clinic clinic = findClinic();
            clinic.setPlan(request.plan().trim());
            clinic.setPlanExpiryDate(request.planExpiryDate());
            clinic.setMessagingEnabled(request.messagingEnabled());
            return toResponse(clinicRepository.save(clinic), appointmentsThisMonth());
        }
    }

    @Transactional
    public AdminClinicResponse updateContact(UUID clinicId, UpdateClinicContactRequest request) {
        try (TenantContext.Scope ignored = TenantContext.use(clinicId)) {
            Clinic clinic = findClinic();
            clinic.setAddress(trimToNull(request.address()));
            clinic.setPhone(trimToNull(request.phone()));
            return toResponse(clinicRepository.save(clinic), appointmentsThisMonth());
        }
    }

    @Transactional
    public AdminDoctorResponse updateDoctor(UUID clinicId, UUID doctorId, UpdateAdminDoctorRequest request) {
        if (request.email() == null && request.password() == null) {
            throw new InvalidStaffRequestException("Provide an email or password to update.");
        }
        if (request.password() != null && request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new InvalidStaffRequestException("Password must not exceed 72 UTF-8 bytes.");
        }
        try (TenantContext.Scope ignored = TenantContext.use(clinicId)) {
            StaffUser doctor = staffUserRepository.findByIdAndClinic_IdAndRole(
                            doctorId, TenantContext.requireClinicId(), StaffRole.DOCTOR)
                    .orElseThrow(() -> new NotFoundException("Doctor not found."));
            if (request.email() != null) {
                String email = request.email().trim().toLowerCase(Locale.ROOT);
                staffUserRepository.findByEmailIgnoreCase(email)
                        .filter(existing -> !existing.getId().equals(doctorId))
                        .ifPresent(existing -> {
                            throw new InvalidStaffRequestException("A staff account with this email already exists.");
                        });
                doctor.setEmail(email);
            }
            if (request.password() != null) {
                doctor.setPasswordHash(passwordEncoder.encode(request.password()));
            }
            try {
                return toDoctorResponse(staffUserRepository.saveAndFlush(doctor));
            } catch (DataIntegrityViolationException exception) {
                if (exception.getCause() instanceof org.hibernate.exception.ConstraintViolationException violation
                        && "uk_staff_user_email".equals(violation.getConstraintName())) {
                    throw new InvalidStaffRequestException("A staff account with this email already exists.");
                }
                throw exception;
            }
        }
    }

    private static void applySessionDefaults(Clinic clinic, CreateAdminClinicRequest request) {
        if (request.bookingOpenTime() != null) {
            clinic.setBookingOpenTime(request.bookingOpenTime());
        }
        if (request.sessions() == null) {
            return;
        }
        Set<SessionType> seen = EnumSet.noneOf(SessionType.class);
        for (AdminClinicSessionRequest session : request.sessions()) {
            if (!seen.add(session.type())) {
                throw new InvalidStaffRequestException("Duplicate session type: " + session.type() + ".");
            }
            if (!session.startTime().isBefore(session.endTime())) {
                throw new InvalidStaffRequestException(
                        session.type() + " session startTime must be before endTime.");
            }
            if (session.type() == SessionType.MORNING) {
                clinic.setMorningStart(session.startTime());
                clinic.setMorningEnd(session.endTime());
                clinic.setMorningMaxPerShift(session.maxAppointments());
            } else {
                clinic.setEveningStart(session.startTime());
                clinic.setEveningEnd(session.endTime());
                clinic.setEveningMaxPerShift(session.maxAppointments());
            }
        }
        clinic.setMaxPerShift(Math.max(clinic.getMorningMaxPerShift(), clinic.getEveningMaxPerShift()));
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private Clinic findClinic() {
        return clinicRepository.findById(TenantContext.requireClinicId())
                .orElseThrow(() -> new NotFoundException("Clinic not found."));
    }

    private long appointmentsThisMonth() {
        LocalDate monthStart = clock.instant().atZone(CLINIC_TIME_ZONE).toLocalDate().withDayOfMonth(1);
        return bookingRepository.countBySession_Clinic_IdAndSession_DateGreaterThanEqualAndSession_DateLessThan(
                TenantContext.requireClinicId(),
                monthStart,
                monthStart.plusMonths(1)
        );
    }

    private AdminClinicResponse toResponse(Clinic clinic, long appointmentsThisMonth) {
        LocalDate today = clock.instant().atZone(CLINIC_TIME_ZONE).toLocalDate();
        ClinicStatus status = clinic.getPlanExpiryDate() != null
                && clinic.getPlanExpiryDate().isBefore(today)
                ? ClinicStatus.EXPIRED
                : ClinicStatus.valueOf(clinic.getStatus());
        return new AdminClinicResponse(
                clinic.getId(),
                clinic.getName(),
                clinic.getSlug(),
                status,
                clinic.getPlan(),
                clinic.getPlanExpiryDate(),
                clinic.isMessagingEnabled(),
                appointmentsThisMonth,
                staffUserRepository.findByClinic_IdAndRoleOrderByFullNameAscIdAsc(clinic.getId(), StaffRole.DOCTOR)
                        .stream().map(this::toDoctorResponse).toList(),
                clinic.getAddress(),
                clinic.getPhone()
        );
    }

    private AdminDoctorResponse toDoctorResponse(StaffUser doctor) {
        return new AdminDoctorResponse(doctor.getId(), doctor.getFullName(), doctor.getEmail(), doctor.isActive());
    }
}
