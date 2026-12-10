package com.example.dentalbackend.dto;

import jakarta.validation.constraints.Size;

public record UpdateClinicContactRequest(
        @Size(max = 500) String address,
        @Size(max = 30) String phone
) {
}
