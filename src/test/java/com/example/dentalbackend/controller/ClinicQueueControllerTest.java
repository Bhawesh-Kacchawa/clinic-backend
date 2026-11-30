package com.example.dentalbackend.controller;

import com.example.dentalbackend.dto.UpdateClinicSessionByTypeRequest;
import com.example.dentalbackend.entity.SessionType;
import com.example.dentalbackend.security.TenantContext;
import com.example.dentalbackend.service.StaffClinicSessionService;
import com.example.dentalbackend.service.StaffQueueService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.time.LocalTime;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ClinicQueueControllerTest {

    @Test
    void acceptsSessionUpdateAtClinicUrl() throws Exception {
        var service = mock(StaffClinicSessionService.class);
        var mvc = MockMvcBuilders.standaloneSetup(
                new ClinicQueueController(mock(StaffQueueService.class), service)).build();
        UUID clinicId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        String body = """
                {"id":"%s","type":"EVENING","startTime":"17:00","endTime":"21:00",
                 "maxAppointments":20,"bookingOpensAt":"2026-11-29T18:30:00.000Z"}
                """.formatted(sessionId);

        try (TenantContext.Scope ignored = TenantContext.use(clinicId)) {
            mvc.perform(put("/api/clinics/demo-dental/sessions/EVENING")
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isOk());
        }
        verify(service).updateForClinic(eq(clinicId), eq("demo-dental"), eq(SessionType.EVENING),
                eq(new UpdateClinicSessionByTypeRequest(
                        sessionId, SessionType.EVENING, LocalTime.of(17, 0), LocalTime.of(21, 0),
                        20, null, Instant.parse("2026-11-29T18:30:00Z"))));
    }
}
