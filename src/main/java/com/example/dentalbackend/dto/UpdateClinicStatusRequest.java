package com.example.dentalbackend.dto;

import com.example.dentalbackend.entity.ClinicStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateClinicStatusRequest(@NotNull ClinicStatus status) {
}
