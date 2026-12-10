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
                "  123 Main Street  ", "  +91 9876543210  "));
        assertEquals("123 Main Street", response.address());
        assertEquals("+91 9876543210", response.phone());

        var withoutContact = service.createClinic(new CreateAdminClinicRequest(
                "Clinic", "clinic", "BASIC", null, "Doctor", "doctor@example.test", "password",
                " ", null));
        assertNull(withoutContact.address());
        assertNull(withoutContact.phone());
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
