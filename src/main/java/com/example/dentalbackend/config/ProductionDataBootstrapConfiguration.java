package com.example.dentalbackend.config;

import com.example.dentalbackend.entity.BookingStatus;
import com.example.dentalbackend.entity.Clinic;
import com.example.dentalbackend.entity.ClinicSession;
import com.example.dentalbackend.entity.SessionType;
import com.example.dentalbackend.entity.StaffRole;
import com.example.dentalbackend.entity.StaffUser;
import com.example.dentalbackend.repository.ClinicRepository;
import com.example.dentalbackend.repository.ClinicSessionRepository;
import com.example.dentalbackend.repository.StaffUserRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Locale;

@Configuration
@Profile("prod")
public class ProductionDataBootstrapConfiguration {

    @Bean
    CommandLineRunner bootstrapProductionData(
            ClinicRepository clinicRepository,
            StaffUserRepository staffUserRepository,
            ClinicSessionRepository clinicSessionRepository,
            PasswordEncoder passwordEncoder,
            Environment environment
    ) {
        ProductionDataBootstrapper bootstrapper = new ProductionDataBootstrapper(
                clinicRepository,
                staffUserRepository,
                clinicSessionRepository,
                passwordEncoder,
                environment
        );
        return args -> bootstrapper.seed();
    }

    public static class ProductionDataBootstrapper {

        private static final ZoneId CLINIC_TIME_ZONE = ZoneId.of("Asia/Kolkata");

        private final ClinicRepository clinicRepository;
        private final StaffUserRepository staffUserRepository;
        private final ClinicSessionRepository clinicSessionRepository;
        private final PasswordEncoder passwordEncoder;
        private final Environment environment;

        public ProductionDataBootstrapper(
                ClinicRepository clinicRepository,
                StaffUserRepository staffUserRepository,
                ClinicSessionRepository clinicSessionRepository,
                PasswordEncoder passwordEncoder,
                Environment environment
        ) {
            this.clinicRepository = clinicRepository;
            this.staffUserRepository = staffUserRepository;
            this.clinicSessionRepository = clinicSessionRepository;
            this.passwordEncoder = passwordEncoder;
            this.environment = environment;
        }

        public void seed() {
            seedSuperAdminIfConfigured();
            if (clinicRepository.count() > 0) {
                return;
            }

            Clinic clinic = new Clinic();
            clinic.setName(requiredProperty("app.bootstrap.clinic-name"));
            clinic.setSlug(requiredProperty("app.bootstrap.clinic-slug"));
            clinic = clinicRepository.save(clinic);

            StaffUser doctor = new StaffUser();
            doctor.setClinic(clinic);
            doctor.setFullName(requiredProperty("app.bootstrap.doctor-name"));
            doctor.setEmail(requiredProperty("app.bootstrap.doctor-email").trim().toLowerCase(Locale.ROOT));
            doctor.setPasswordHash(passwordEncoder.encode(requiredProperty("app.bootstrap.doctor-password")));
            doctor.setRole(StaffRole.DOCTOR);
            doctor = staffUserRepository.save(doctor);

            LocalDate today = LocalDate.now(CLINIC_TIME_ZONE);
            boolean afterNoon = !LocalTime.now(CLINIC_TIME_ZONE).isBefore(LocalTime.NOON);
            seedSession(clinic, doctor, today, SessionType.MORNING,
                    LocalTime.of(9, 0), LocalTime.of(13, 0),
                    afterNoon ? BookingStatus.CLOSED : BookingStatus.OPEN);
            seedSession(clinic, doctor, today, SessionType.EVENING,
                    LocalTime.of(17, 0), LocalTime.of(21, 0), BookingStatus.OPEN);
        }

        private void seedSuperAdminIfConfigured() {
            String email = environment.getProperty("app.bootstrap.super-admin-email");
            String password = environment.getProperty("app.bootstrap.super-admin-password");
            if ((email == null || email.isBlank()) && (password == null || password.isBlank())) {
                return;
            }
            if (email == null || email.isBlank() || password == null || password.isBlank()) {
                throw new IllegalStateException(
                        "Both super-admin bootstrap email and password must be configured together.");
            }
            String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
            if (staffUserRepository.existsByEmailIgnoreCase(normalizedEmail)) {
                return;
            }
            StaffUser superAdmin = new StaffUser();
            superAdmin.setFullName(environment.getProperty("app.bootstrap.super-admin-name", "Super Admin"));
            superAdmin.setEmail(normalizedEmail);
            superAdmin.setPasswordHash(passwordEncoder.encode(password));
            superAdmin.setRole(StaffRole.SUPER_ADMIN);
            staffUserRepository.save(superAdmin);
        }

        private void seedSession(
                Clinic clinic,
                StaffUser doctor,
                LocalDate date,
                SessionType type,
                LocalTime startTime,
                LocalTime endTime,
                BookingStatus status
        ) {
            ClinicSession session = new ClinicSession();
            session.setClinic(clinic);
            session.setDoctor(doctor);
            session.setType(type);
            session.setDate(date);
            session.setStartTime(startTime);
            session.setEndTime(endTime);
            session.setMaxAppointments(20);
            session.setAvgMinutes(15);
            session.setBookingOpensAt(date.atStartOfDay(CLINIC_TIME_ZONE).toInstant());
            session.setBookingStatus(status);
            clinicSessionRepository.save(session);
        }

        private String requiredProperty(String key) {
            String value = environment.getProperty(key);
            if (value == null || value.isBlank()) {
                throw new IllegalStateException("Missing required bootstrap property: " + key);
            }
            return value;
        }
    }
}
