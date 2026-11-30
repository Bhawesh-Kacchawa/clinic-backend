package com.example.dentalbackend.controller;

import com.example.dentalbackend.dto.ClinicCallNextResponse;
import com.example.dentalbackend.dto.StaffClinicSessionResponse;
import com.example.dentalbackend.dto.StaffQueueBookingResponse;
import com.example.dentalbackend.dto.UpdateClinicSessionByTypeRequest;
import com.example.dentalbackend.dto.UpdateClinicSessionStatusRequest;
import com.example.dentalbackend.entity.SessionType;
import com.example.dentalbackend.security.StaffPrincipal;
import com.example.dentalbackend.security.TenantContext;
import com.example.dentalbackend.service.StaffClinicSessionService;
import com.example.dentalbackend.service.StaffQueueService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

@RestController
@RequestMapping("/api/clinics/{slug}/sessions/{type}")
public class ClinicQueueController {

    private static final ZoneId CLINIC_TIME_ZONE = ZoneId.of("Asia/Kolkata");

    private final StaffQueueService staffQueueService;
    private final StaffClinicSessionService clinicSessionService;

    public ClinicQueueController(
            StaffQueueService staffQueueService,
            StaffClinicSessionService clinicSessionService
    ) {
        this.staffQueueService = staffQueueService;
        this.clinicSessionService = clinicSessionService;
    }

    @PutMapping
    public StaffClinicSessionResponse updateSession(
            @PathVariable String slug,
            @PathVariable SessionType type,
            @Valid @RequestBody UpdateClinicSessionByTypeRequest request
    ) {
        return clinicSessionService.updateForClinic(TenantContext.requireClinicId(), slug, type, request);
    }

    @PatchMapping("/status")
    public StaffClinicSessionResponse updateStatus(
            @AuthenticationPrincipal StaffPrincipal principal,
            @PathVariable String slug,
            @PathVariable SessionType type,
            @Valid @RequestBody UpdateClinicSessionStatusRequest request
    ) {
        return clinicSessionService.updateStatusForToday(TenantContext.requireClinicId(), slug, type, request.action());
    }

    @PostMapping("/call-next")
    public ClinicCallNextResponse callNext(
            @AuthenticationPrincipal StaffPrincipal principal,
            @PathVariable String slug,
            @PathVariable SessionType type
    ) {
        return staffQueueService.callNextForToday(
                principal.staffId(),
                TenantContext.requireClinicId(),
                slug,
                type
        );
    }

    @PostMapping("/undo")
    public StaffQueueBookingResponse undo(
            @AuthenticationPrincipal StaffPrincipal principal,
            @PathVariable String slug,
            @PathVariable SessionType type
    ) {
        LocalDate today = LocalDate.now(CLINIC_TIME_ZONE);
        UUID sessionId = staffQueueService.getSessionIdForClinicSlugDateAndType(
                TenantContext.requireClinicId(),
                slug,
                today,
                type
        );
        return staffQueueService.undoLastSessionAction(principal.staffId(), TenantContext.requireClinicId(), sessionId);
    }
}
