package com.example.dentalbackend.dto;

import com.example.dentalbackend.entity.SessionType;

import java.time.LocalTime;

public record ClinicShiftResponse(SessionType name, LocalTime start, LocalTime end) {
}
