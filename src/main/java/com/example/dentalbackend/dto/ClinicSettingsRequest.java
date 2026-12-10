package com.example.dentalbackend.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.time.LocalTime;

public record ClinicSettingsRequest(
        @NotNull LocalTime morningStart,
        @NotNull LocalTime morningEnd,
        @NotNull LocalTime eveningStart,
        @NotNull LocalTime eveningEnd,
        @Positive int maxPerShift,
        @Positive int avgMinutesPerPatient,
        @NotNull LocalTime bookingOpenTime,
        boolean bookingEnabled,
        @Positive Integer morningMaxPerShift,
        @Positive Integer eveningMaxPerShift
) {
}
