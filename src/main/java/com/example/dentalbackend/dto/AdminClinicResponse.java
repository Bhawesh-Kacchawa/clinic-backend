package com.example.dentalbackend.dto;

import com.example.dentalbackend.entity.ClinicStatus;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record AdminClinicResponse(
        UUID id,
        String name,
        String slug,
        ClinicStatus status,
        String plan,
        LocalDate planExpiryDate,
        boolean messagingEnabled,
        long appointmentsThisMonth,
        List<AdminDoctorResponse> doctors,
        String address,
        String phone
) {
}
