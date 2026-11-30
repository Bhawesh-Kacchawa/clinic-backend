package com.example.dentalbackend.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UpdateAdminDoctorRequest(
        @Email @Size(max = 254) @Pattern(regexp = ".*\\S.*") String email,
        @Size(max = 72) @Pattern(regexp = "(?s).*\\S.*") String password
) {
}
