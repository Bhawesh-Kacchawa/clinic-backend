package com.example.dentalbackend.dto;

import java.time.Instant;
import java.util.List;

public record PublicClinicResponse(
        String name,
        String logoUrl,
        String phone,
        String address,
        boolean bookingAvailable,
        String message,
        Instant bookingOpensAt,
        List<ClinicShiftResponse> shifts
) {
}
