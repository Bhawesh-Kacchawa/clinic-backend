package com.example.dentalbackend.dto;

import com.example.dentalbackend.entity.SessionType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.time.LocalTime;

public record AdminClinicSessionRequest(
        @NotNull SessionType type,
        @NotNull LocalTime startTime,
        @NotNull LocalTime endTime,
        @NotNull @Positive Integer maxAppointments
) {
}
