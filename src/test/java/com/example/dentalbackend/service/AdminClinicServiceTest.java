package com.example.dentalbackend.service;

import com.example.dentalbackend.dto.CreateAdminClinicRequest;
import com.example.dentalbackend.entity.Clinic;
import com.example.dentalbackend.repository.BookingRepository;
import com.example.dentalbackend.repository.ClinicRepository;
import com.example.dentalbackend.repository.StaffUserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AdminClinicServiceTest {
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
}
