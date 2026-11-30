package com.example.dentalbackend.dto;

import java.util.UUID;

public record AdminDoctorResponse(UUID id, String name, String email, boolean active) {
}
