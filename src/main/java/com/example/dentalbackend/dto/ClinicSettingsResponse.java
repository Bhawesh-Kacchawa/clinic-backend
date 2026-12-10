package com.example.dentalbackend.dto;

import java.time.LocalTime;

public record ClinicSettingsResponse(
        LocalTime morningStart,
        LocalTime morningEnd,
        LocalTime eveningStart,
        LocalTime eveningEnd,
        int maxPerShift,
        int avgMinutesPerPatient,
        LocalTime bookingOpenTime,
        boolean bookingEnabled,
        int morningMaxPerShift,
        int eveningMaxPerShift
) {
}
