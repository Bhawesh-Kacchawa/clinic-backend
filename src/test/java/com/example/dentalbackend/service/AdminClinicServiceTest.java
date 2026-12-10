package com.example.dentalbackend.service;

import com.example.dentalbackend.dto.CreateAdminClinicRequest;
import com.example.dentalbackend.dto.UpdateClinicContactRequest;
import com.example.dentalbackend.entity.Clinic;
import com.example.dentalbackend.entity.ClinicStatus;
import com.example.dentalbackend.repository.BookingRepository;
import com.example.dentalbackend.repository.ClinicRepository;
import com.example.dentalbackend.repository.StaffUserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AdminClinicServiceTest {
    @Test
    void reportsExpiredPlanStatusOnlyAfterExpiryDate() {
        ClinicRepository clinics = mock(ClinicRepository.class);
        StaffUserRepository staff = mock(StaffUserRepository.class);
        Clinic expiredClinic = clinicWithPlanExpiry(LocalDate.of(2026, 1, 1));
        Clinic expiringTodayClinic = clinicWithPlanExpiry(LocalDate.of(2026, 1, 2));
        when(clinics.findAll()).thenReturn(List.of(expiredClinic, expiringTodayClinic));
        AdminClinicService service = new AdminClinicService(
                clinics,
                staff,
                mock(BookingRepository.class),
                mock(PasswordEncoder.class),
                Clock.fixed(Instant.parse("2026-01-02T12:00:00Z"), ZoneOffset.UTC)
        );

        var responses = service.getClinics();

        assertEquals(ClinicStatus.EXPIRED, responses.get(0).status());
        assertEquals(ClinicStatus.ACTIVE, responses.get(1).status());
    }

    @Test
    void createsClinicWithContactDetailsAndAcceptsMissingDetails() {
        ClinicRepository clinics = mock(ClinicRepository.class);
        StaffUserRepository staff = mock(StaffUserRepository.class);
        AdminClinicService service = new AdminClinicService(
                clinics, staff, mock(BookingRepository.class), mock(PasswordEncoder.class), Clock.systemUTC());
        when(clinics.saveAndFlush(any(Clinic.class))).thenAnswer(invocation -> {
            Clinic clinic = invocation.getArgument(0);
            clinic.setId(UUID.randomUUID());
            return clinic;
        });

        var response = service.createClinic(new CreateAdminClinicRequest(
                "Clinic", "clinic", "BASIC", null, "Doctor", "doctor@example.test", "password",
                "  123 Main Street  ", "  +91 9876543210  ", null, null));
        assertEquals("123 Main Street", response.address());
        assertEquals("+91 9876543210", response.phone());

        var withoutContact = service.createClinic(new CreateAdminClinicRequest(
                "Clinic", "clinic", "BASIC", null, "Doctor", "doctor@example.test", "password",
                " ", null, null, null));
        assertNull(withoutContact.address());
        assertNull(withoutContact.phone());
    }

    @Test
    void createsClinicWithSessionDefaultsFromPayload() {
        ClinicRepository clinics = mock(ClinicRepository.class);
        AdminClinicService service = new AdminClinicService(
                clinics, mock(StaffUserRepository.class), mock(BookingRepository.class),
                mock(PasswordEncoder.class), Clock.systemUTC());
        when(clinics.saveAndFlush(any(Clinic.class))).thenAnswer(invocation -> {
            Clinic clinic = invocation.getArgument(0);
            clinic.setId(UUID.randomUUID());
            return clinic;
        });

        service.createClinic(new CreateAdminClinicRequest(
                "derma clinic", "derma-clinic", "FREE", null, "dr. Nita", "derma@clinic.test", "1234",
                "Ajmer, ramganj", "6677667766", java.time.LocalTime.of(8, 0),
                List.of(
                        new com.example.dentalbackend.dto.AdminClinicSessionRequest(
                                com.example.dentalbackend.entity.SessionType.MORNING,
                                java.time.LocalTime.of(9, 30), java.time.LocalTime.of(13, 0), 30),
                        new com.example.dentalbackend.dto.AdminClinicSessionRequest(
                                com.example.dentalbackend.entity.SessionType.EVENING,
                                java.time.LocalTime.of(16, 0), java.time.LocalTime.of(20, 0), 15))));

        var captor = org.mockito.ArgumentCaptor.forClass(Clinic.class);
        org.mockito.Mockito.verify(clinics).saveAndFlush(captor.capture());
        Clinic saved = captor.getValue();
        assertEquals(java.time.LocalTime.of(8, 0), saved.getBookingOpenTime());
        assertEquals(java.time.LocalTime.of(9, 30), saved.getMorningStart());
        assertEquals(java.time.LocalTime.of(16, 0), saved.getEveningStart());
        assertEquals(java.time.LocalTime.of(20, 0), saved.getEveningEnd());
        assertEquals(30, saved.getMorningMaxPerShift());
        assertEquals(15, saved.getEveningMaxPerShift());
    }

    @Test
    void updatesContactDetailsOfExistingClinic() {
        ClinicRepository clinics = mock(ClinicRepository.class);
        Clinic clinic = clinicWithPlanExpiry(null);
        when(clinics.findById(clinic.getId())).thenReturn(java.util.Optional.of(clinic));
        when(clinics.save(any(Clinic.class))).thenAnswer(invocation -> invocation.getArgument(0));
        AdminClinicService service = new AdminClinicService(
                clinics, mock(StaffUserRepository.class), mock(BookingRepository.class),
                mock(PasswordEncoder.class), Clock.systemUTC());

        var response = service.updateContact(clinic.getId(),
                new UpdateClinicContactRequest("  45 Park Road ", " 9876543210 "));

        assertEquals("45 Park Road", response.address());
        assertEquals("9876543210", response.phone());
        assertEquals("45 Park Road", clinic.getAddress());
        assertEquals("9876543210", clinic.getPhone());
    }

    private Clinic clinicWithPlanExpiry(LocalDate planExpiryDate) {
        Clinic clinic = new Clinic();
        clinic.setId(UUID.randomUUID());
        clinic.setName("Clinic");
        clinic.setSlug(UUID.randomUUID().toString());
        clinic.setPlanExpiryDate(planExpiryDate);
        clinic.setStatus(ClinicStatus.ACTIVE.name());
        return clinic;
    }
}
