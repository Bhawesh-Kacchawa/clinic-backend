package com.example.dentalbackend.dto;

import java.util.UUID;

public record LoginResponse(
        String accessToken,
        String token,
        String tokenType,
        long expiresIn,
        String role,
        String doctorName,
        UUID clinicId,
        String clinicName,
        String clinicSlug,
        Boolean planExpired,
        Long daysLeft
) {
}
