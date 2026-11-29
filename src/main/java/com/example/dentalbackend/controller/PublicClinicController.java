package com.example.dentalbackend.controller;

import com.example.dentalbackend.dto.CreatePublicBookingRequest;
import com.example.dentalbackend.dto.PublicBookingResponse;
import com.example.dentalbackend.dto.PublicClinicResponse;
import com.example.dentalbackend.service.PublicBookingService;
import com.example.dentalbackend.service.PublicClinicService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/public/clinics/{slug}")
public class PublicClinicController {

    private final PublicClinicService publicClinicService;
    private final PublicBookingService publicBookingService;

    public PublicClinicController(
            PublicClinicService publicClinicService,
            PublicBookingService publicBookingService
    ) {
        this.publicClinicService = publicClinicService;
        this.publicBookingService = publicBookingService;
    }

    @GetMapping
    public PublicClinicResponse getClinic(@PathVariable String slug) {
        return publicClinicService.getClinic(slug);
    }

    @PostMapping("/appointments")
    @ResponseStatus(HttpStatus.CREATED)
    public PublicBookingResponse createBooking(
            @PathVariable String slug,
            @Valid @RequestBody CreatePublicBookingRequest request
    ) {
        return publicBookingService.createBookingForClinic(slug, request);
    }
}
