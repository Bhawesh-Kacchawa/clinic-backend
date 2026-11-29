package com.example.dentalbackend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record UpdateClinicPlanRequest(
        @NotBlank @Size(max = 50) String plan,
        LocalDate planExpiryDate,
        boolean messagingEnabled
) {
}
