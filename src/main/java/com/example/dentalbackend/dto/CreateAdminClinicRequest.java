package com.example.dentalbackend.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public record CreateAdminClinicRequest(
        @NotBlank @Size(max = 150) String name,
        @NotBlank @Size(max = 100) @Pattern(regexp = "[a-z0-9-]+") String slug,
        @NotBlank @Size(max = 50) String plan,
        LocalDate planExpiryDate,
        @NotBlank @Size(max = 150) String doctorName,
        @NotBlank @Email @Size(max = 254) String doctorEmail,
        @NotBlank @Size(max = 72) String tempPassword,
        @Size(max = 500) String address,
        @Size(max = 30) String phone,
        LocalTime bookingOpenTime,
        @Size(max = 2) List<@Valid @NotNull AdminClinicSessionRequest> sessions
) {
}
