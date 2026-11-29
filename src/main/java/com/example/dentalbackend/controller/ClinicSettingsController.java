package com.example.dentalbackend.controller;

import com.example.dentalbackend.dto.ClinicSettingsRequest;
import com.example.dentalbackend.dto.ClinicSettingsResponse;
import com.example.dentalbackend.security.StaffPrincipal;
import com.example.dentalbackend.security.TenantContext;
import com.example.dentalbackend.service.ClinicSettingsService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/clinic/settings")
public class ClinicSettingsController {

    private final ClinicSettingsService clinicSettingsService;

    public ClinicSettingsController(ClinicSettingsService clinicSettingsService) {
        this.clinicSettingsService = clinicSettingsService;
    }

    @GetMapping
    public ClinicSettingsResponse getSettings(@AuthenticationPrincipal StaffPrincipal principal) {
        return clinicSettingsService.getSettings(TenantContext.requireClinicId());
    }

    @PutMapping
    public ClinicSettingsResponse updateSettings(
            @AuthenticationPrincipal StaffPrincipal principal,
            @Valid @RequestBody ClinicSettingsRequest request
    ) {
        return clinicSettingsService.updateSettings(TenantContext.requireClinicId(), request);
    }
}
