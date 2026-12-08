package com.example.dentalbackend.dto;

import com.example.dentalbackend.entity.SessionType;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.time.LocalTime;
import java.util.UUID;

public record UpdateClinicSessionByTypeRequest(
        @NotNull UUID id,
        SessionType type,
        LocalTime startTime,
        LocalTime endTime,
        @Min(1) Integer maxAppointments,
        @Min(1) Integer avgMinutes,
        Instant bookingOpensAt
) {
    public UpdateClinicSessionRequest toUpdateRequest() {
        return new UpdateClinicSessionRequest(id, startTime, endTime, maxAppointments, avgMinutes, bookingOpensAt);
    }
}
