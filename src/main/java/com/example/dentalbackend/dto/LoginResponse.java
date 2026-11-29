package com.example.dentalbackend.dto;

import java.util.UUID;

public record LoginResponse(
        String accessToken,
        String token,
        String tokenType,
        long expiresIn,
        String role,
        UUID clinicId,
        String clinicName,
        Boolean planExpired,
        Long daysLeft
) {
}
