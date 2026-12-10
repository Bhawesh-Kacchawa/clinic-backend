package com.example.dentalbackend.controller;

import com.example.dentalbackend.dto.AdminClinicResponse;
import com.example.dentalbackend.dto.AdminDoctorResponse;
import com.example.dentalbackend.dto.CreateAdminClinicRequest;
import com.example.dentalbackend.dto.UpdateAdminDoctorRequest;
import com.example.dentalbackend.dto.UpdateClinicContactRequest;
import com.example.dentalbackend.dto.UpdateClinicPlanRequest;
import com.example.dentalbackend.dto.UpdateClinicStatusRequest;
import com.example.dentalbackend.service.AdminClinicService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/clinics")
public class AdminClinicController {

    private final AdminClinicService adminClinicService;

    public AdminClinicController(AdminClinicService adminClinicService) {
        this.adminClinicService = adminClinicService;
    }

    @GetMapping
    public List<AdminClinicResponse> getClinics() {
        return adminClinicService.getClinics();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AdminClinicResponse createClinic(@Valid @RequestBody CreateAdminClinicRequest request) {
        return adminClinicService.createClinic(request);
    }

    @PatchMapping("/{id}/status")
    public AdminClinicResponse updateStatus(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateClinicStatusRequest request
    ) {
        return adminClinicService.updateStatus(id, request);
    }

    @PatchMapping("/{id}/plan")
    public AdminClinicResponse updatePlan(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateClinicPlanRequest request
    ) {
        return adminClinicService.updatePlan(id, request);
    }

    @PatchMapping("/{id}/contact")
    public AdminClinicResponse updateContact(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateClinicContactRequest request
    ) {
        return adminClinicService.updateContact(id, request);
    }

    @PatchMapping("/{id}/doctors/{doctorId}")
    public AdminDoctorResponse updateDoctor(
            @PathVariable UUID id,
            @PathVariable UUID doctorId,
            @Valid @RequestBody UpdateAdminDoctorRequest request
    ) {
        return adminClinicService.updateDoctor(id, doctorId, request);
    }
}
