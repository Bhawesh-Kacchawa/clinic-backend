package com.example.dentalbackend.service;

import com.example.dentalbackend.dto.ClinicSettingsRequest;
import com.example.dentalbackend.dto.ClinicSettingsResponse;
import com.example.dentalbackend.entity.Clinic;
import com.example.dentalbackend.exception.InvalidStaffRequestException;
import com.example.dentalbackend.exception.NotFoundException;
import com.example.dentalbackend.repository.ClinicRepository;
import com.example.dentalbackend.security.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class ClinicSettingsService {

    private final ClinicRepository clinicRepository;

    public ClinicSettingsService(ClinicRepository clinicRepository) {
        this.clinicRepository = clinicRepository;
    }

    @Transactional(readOnly = true)
    public ClinicSettingsResponse getSettings(UUID clinicId) {
        TenantContext.verifyClinicId(clinicId);
        return toResponse(findClinic(clinicId));
    }

    @Transactional
    public ClinicSettingsResponse updateSettings(UUID clinicId, ClinicSettingsRequest request) {
        TenantContext.verifyClinicId(clinicId);
        if (!request.morningStart().isBefore(request.morningEnd())) {
            throw new InvalidStaffRequestException("morningStart must be before morningEnd.");
        }
        if (!request.eveningStart().isBefore(request.eveningEnd())) {
            throw new InvalidStaffRequestException("eveningStart must be before eveningEnd.");
        }
        Clinic clinic = findClinic(clinicId);
        clinic.setMorningStart(request.morningStart());
        clinic.setMorningEnd(request.morningEnd());
        clinic.setEveningStart(request.eveningStart());
        clinic.setEveningEnd(request.eveningEnd());
        clinic.setMaxPerShift(request.maxPerShift());
        clinic.setMorningMaxPerShift(request.morningMaxPerShift() != null
                ? request.morningMaxPerShift() : request.maxPerShift());
        clinic.setEveningMaxPerShift(request.eveningMaxPerShift() != null
                ? request.eveningMaxPerShift() : request.maxPerShift());
        clinic.setAvgMinutesPerPatient(request.avgMinutesPerPatient());
        clinic.setBookingOpenTime(request.bookingOpenTime());
        clinic.setBookingEnabled(request.bookingEnabled());
        return toResponse(clinicRepository.save(clinic));
    }

    private Clinic findClinic(UUID clinicId) {
        return clinicRepository.findById(clinicId)
                .orElseThrow(() -> new NotFoundException("Clinic not found."));
    }

    private ClinicSettingsResponse toResponse(Clinic clinic) {
        return new ClinicSettingsResponse(
                clinic.getMorningStart(),
                clinic.getMorningEnd(),
                clinic.getEveningStart(),
                clinic.getEveningEnd(),
                clinic.getMaxPerShift(),
                clinic.getAvgMinutesPerPatient(),
                clinic.getBookingOpenTime(),
                clinic.isBookingEnabled(),
                clinic.getMorningMaxPerShift(),
                clinic.getEveningMaxPerShift()
        );
    }
}
