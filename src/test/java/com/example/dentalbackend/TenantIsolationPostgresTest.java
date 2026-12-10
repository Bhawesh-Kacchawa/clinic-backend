package com.example.dentalbackend;

import com.example.dentalbackend.entity.BookingStatus;
import com.example.dentalbackend.entity.Booking;
import com.example.dentalbackend.entity.BookingSource;
import com.example.dentalbackend.entity.BookingState;
import com.example.dentalbackend.entity.Clinic;
import com.example.dentalbackend.entity.ClinicSession;
import com.example.dentalbackend.entity.SessionType;
import com.example.dentalbackend.entity.StaffRole;
import com.example.dentalbackend.entity.StaffUser;
import com.example.dentalbackend.dto.CreateAdminClinicRequest;
import com.example.dentalbackend.repository.ClinicRepository;
import com.example.dentalbackend.repository.BookingRepository;
import com.example.dentalbackend.repository.ClinicSessionRepository;
import com.example.dentalbackend.repository.StaffUserRepository;
import com.example.dentalbackend.security.JwtService;
import com.example.dentalbackend.security.TenantContext;
import com.example.dentalbackend.service.PublicBookingRateLimiter;
import com.example.dentalbackend.service.AdminClinicService;
import com.example.dentalbackend.service.PublicClinicService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Base64;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

@EnabledIfEnvironmentVariable(named = "TENANT_TEST_DB_URL", matches = ".+")
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class TenantIsolationPostgresTest {

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("TENANT_TEST_DB_URL"));
        registry.add("spring.datasource.username", () -> System.getenv("TENANT_TEST_DB_USER"));
        registry.add("spring.datasource.password", () -> System.getenv().getOrDefault("TENANT_TEST_DB_PASSWORD", ""));
        registry.add("app.jwt.secret", () -> Base64.getEncoder().encodeToString(
                "test-secret-with-more-than-32-bytes-for-hmac".getBytes(StandardCharsets.UTF_8)));
    }

    @Autowired private ClinicRepository clinics;
    @Autowired private BookingRepository bookings;
    @Autowired private StaffUserRepository staff;
    @Autowired private ClinicSessionRepository sessions;
    @Autowired private JwtService jwtService;
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager transactions;
    @Autowired private PublicBookingRateLimiter rateLimiter;
    @Autowired private AdminClinicService adminClinicService;
    @Autowired private PublicClinicService publicClinicService;
    @Autowired private PasswordEncoder passwordEncoder;

    private Clinic clinicA;
    private Clinic clinicB;
    private StaffUser doctorA;
    private ClinicSession sessionB;
    private String tokenA;
    private String clientIp;

    @BeforeEach
    void setUp() {
        clientIp = "2001:db8::" + UUID.randomUUID().toString().substring(0, 4)
                + ":" + UUID.randomUUID().toString().substring(0, 4);
        clinicA = saveClinic();
        clinicB = saveClinic();
        doctorA = saveDoctor(clinicA);
        StaffUser doctorB = saveDoctor(clinicB);
        sessionB = new ClinicSession();
        sessionB.setClinic(clinicB);
        sessionB.setDoctor(doctorB);
        sessionB.setType(SessionType.EVENING);
        sessionB.setDate(LocalDate.now(ZoneId.of("Asia/Kolkata")));
        sessionB.setStartTime(LocalTime.of(17, 0));
        sessionB.setEndTime(LocalTime.of(21, 0));
        sessionB.setMaxAppointments(20);
        sessionB.setAvgMinutes(15);
        sessionB.setBookingOpensAt(Instant.now().minusSeconds(60));
        sessionB.setBookingStatus(BookingStatus.OPEN);
        sessionB = sessions.saveAndFlush(sessionB);
        tokenA = jwtService.createToken(doctorA);
    }

    @Test
    void foreignRecordsReturnNotFoundAndBodyCannotChangeTenant() throws Exception {
        String bearer = "Bearer " + tokenA;
        mvc.perform(get("/api/staff/sessions/{id}/queue", sessionB.getId()).header("Authorization", bearer))
                .andExpect(status().isNotFound());
        mvc.perform(patch("/api/staff/sessions/{id}/status", sessionB.getId())
                        .header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"Close\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/public/clinics/{slug}/appointments", clinicA.getSlug())
                        .with(fromIp(clientIp))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sessionId":"%s","patientName":"Patient","phone":"5550000000"}
                                """.formatted(sessionB.getId())))
                .andExpect(status().isNotFound());
        mvc.perform(put("/api/clinic/settings")
                        .header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"clinicId":"%s","morningStart":"09:00","morningEnd":"13:00",
                                 "eveningStart":"17:00","eveningEnd":"21:00","maxPerShift":7,
                                 "avgMinutesPerPatient":15,"bookingOpenTime":"00:00","bookingEnabled":true}
                                """.formatted(clinicB.getId())))
                .andExpect(status().isOk());
        clinics.flush();
        assertEquals(7, clinics.findById(clinicA.getId()).orElseThrow().getMaxPerShift());
        assertEquals(20, clinics.findById(clinicB.getId()).orElseThrow().getMaxPerShift());
    }

    @Test
    void updatesSessionByClinicSlugAndTypeWithoutCrossingTenants() throws Exception {
        ClinicSession ownSession = new ClinicSession();
        ownSession.setClinic(clinicA);
        ownSession.setDoctor(doctorA);
        ownSession.setType(SessionType.EVENING);
        ownSession.setDate(LocalDate.now(ZoneId.of("Asia/Kolkata")).minusDays(1));
        ownSession.setStartTime(LocalTime.of(11, 30));
        ownSession.setEndTime(LocalTime.of(15, 30));
        ownSession.setMaxAppointments(20);
        ownSession.setAvgMinutes(15);
        ownSession.setBookingOpensAt(Instant.parse("2026-11-29T18:30:00Z"));
        ownSession.setBookingStatus(BookingStatus.OPEN);
        ownSession = sessions.saveAndFlush(ownSession);
        String bearer = "Bearer " + tokenA;
        String body = """
                {"id":"%s","type":"EVENING","startTime":"17:00","endTime":"21:00",
                 "maxAppointments":20,"bookingOpensAt":"2026-11-29T18:30:00.000Z"}
                """.formatted(ownSession.getId());

        mvc.perform(put("/api/clinics/{slug}/sessions/EVENING", clinicA.getSlug())
                        .header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(ownSession.getId().toString()))
                .andExpect(jsonPath("$.startTime").value("17:00:00"))
                .andExpect(jsonPath("$.endTime").value("21:00:00"))
                .andExpect(jsonPath("$.avgMinutes").value(15));
        sessions.flush();
        assertEquals(LocalTime.of(17, 0), sessions.findById(ownSession.getId()).orElseThrow().getStartTime());

        mvc.perform(put("/api/clinics/{slug}/sessions/EVENING", clinicB.getSlug())
                        .header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNotFound());
        mvc.perform(put("/api/clinics/{slug}/sessions/EVENING", clinicA.getSlug())
                        .header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                        .content(body.replace(ownSession.getId().toString(), sessionB.getId().toString())))
                .andExpect(status().isNotFound());
        mvc.perform(put("/api/clinics/{slug}/sessions/MORNING", clinicA.getSlug())
                        .header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                        .content(body.replace("\"EVENING\"", "\"MORNING\"")))
                .andExpect(status().isNotFound());
        mvc.perform(put("/api/clinics/{slug}/sessions/MORNING", clinicA.getSlug())
                        .header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
        mvc.perform(put("/api/clinics/{slug}/sessions/EVENING", clinicA.getSlug())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenStopsWorkingAfterStaffIsDeactivatedOrMoved() throws Exception {
        String bearer = "Bearer " + tokenA;
        mvc.perform(get("/api/clinic/settings").header("Authorization", bearer))
                .andExpect(status().isOk());
        doctorA.setActive(false);
        staff.saveAndFlush(doctorA);
        mvc.perform(get("/api/clinic/settings").header("Authorization", bearer))
                .andExpect(status().isUnauthorized());
        doctorA.setActive(true);
        doctorA.setClinic(clinicB);
        staff.saveAndFlush(doctorA);
        mvc.perform(get("/api/clinic/settings").header("Authorization", bearer))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void legacyPublicBookingUsesTheResolvedSessionClinicAndRestoresContext() throws Exception {
        var result = mvc.perform(post("/api/public/bookings")
                        .with(fromIp(clientIp))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sessionId":"%s","patientName":"Patient","phone":"5550000000"}
                                """.formatted(sessionB.getId())))
                .andExpect(status().isCreated())
                .andReturn();
        UUID bookingId = UUID.fromString(
                objectMapper.readTree(result.getResponse().getContentAsString()).get("bookingId").asText());
        assertEquals(clinicB.getId(), bookings.findById(bookingId).orElseThrow().getClinic().getId());
        mvc.perform(get("/api/public/bookings/{id}", bookingId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingId").value(bookingId.toString()));
        assertThrows(IllegalStateException.class, TenantContext::requireClinicId);
    }

    @Test
    void legacySessionTypeStillUsesDefaultClinic() throws Exception {
        clinicB.setSlug("demo-dental");
        clinics.saveAndFlush(clinicB);
        mvc.perform(post("/api/public/bookings")
                        .with(fromIp(clientIp))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sessionId":"EVENING","patientName":"Patient","phone":"5550000000"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.session.sessionId").value(sessionB.getId().toString()));
    }

    @Test
    void onlySuperAdminCanManageOtherClinics() throws Exception {
        StaffUser admin = new StaffUser();
        admin.setFullName("Test admin");
        admin.setEmail(UUID.randomUUID() + "@example.test");
        admin.setPasswordHash("test");
        admin.setRole(StaffRole.SUPER_ADMIN);
        admin = staff.saveAndFlush(admin);
        mvc.perform(patch("/api/admin/clinics/{id}/status", clinicB.getId())
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SUSPENDED\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/api/admin/clinics/{id}/status", clinicB.getId())
                        .header("Authorization", "Bearer " + jwtService.createToken(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SUSPENDED\"}"))
                .andExpect(status().isOk());
        assertEquals("SUSPENDED", clinics.findById(clinicB.getId()).orElseThrow().getStatus());
        assertThrows(IllegalStateException.class, TenantContext::requireClinicId);
    }

    @Test
    void receptionistCanReadButNotUpdateSettings() throws Exception {
        StaffUser receptionist = saveDoctor(clinicA);
        receptionist.setRole(StaffRole.RECEPTIONIST);
        staff.saveAndFlush(receptionist);
        String bearer = "Bearer " + jwtService.createToken(receptionist);
        mvc.perform(get("/api/clinic/settings").header("Authorization", bearer))
                .andExpect(status().isOk());
        mvc.perform(put("/api/clinic/settings").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"morningStart":"09:00","morningEnd":"13:00",
                                 "eveningStart":"17:00","eveningEnd":"21:00","maxPerShift":7,
                                 "avgMinutesPerPatient":15,"bookingOpenTime":"00:00","bookingEnabled":true}
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void unavailableProfileBlocksBothBookingRoutesIncludingFutureSessions() throws Exception {
        sessionB.setBookingStatus(BookingStatus.PAUSED);
        sessions.saveAndFlush(sessionB);
        ClinicSession morning = new ClinicSession();
        morning.setClinic(clinicB);
        morning.setDoctor(sessionB.getDoctor());
        morning.setType(SessionType.MORNING);
        morning.setDate(sessionB.getDate());
        morning.setStartTime(LocalTime.of(9, 0));
        morning.setEndTime(LocalTime.of(13, 0));
        morning.setMaxAppointments(20);
        morning.setAvgMinutes(15);
        morning.setBookingOpensAt(Instant.now().minusSeconds(60));
        morning.setBookingStatus(BookingStatus.PAUSED);
        sessions.saveAndFlush(morning);
        ClinicSession future = new ClinicSession();
        future.setClinic(clinicB);
        future.setDoctor(sessionB.getDoctor());
        future.setType(SessionType.EVENING);
        future.setDate(sessionB.getDate().plusDays(1));
        future.setStartTime(sessionB.getStartTime());
        future.setEndTime(sessionB.getEndTime());
        future.setMaxAppointments(20);
        future.setAvgMinutes(15);
        future.setBookingOpensAt(Instant.now().minusSeconds(60));
        future.setBookingStatus(BookingStatus.OPEN);
        future = sessions.saveAndFlush(future);
        var profile = mvc.perform(get("/api/public/clinics/{slug}", clinicB.getSlug()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingAvailable").value(false))
                .andReturn();
        String message = objectMapper.readTree(profile.getResponse().getContentAsString()).get("message").asText();
        String booking = """
                {"sessionId":"%s","patientName":"Patient","phone":"5550000000"}
                """.formatted(future.getId());
        mvc.perform(post("/api/public/bookings").with(fromIp(clientIp))
                        .contentType(MediaType.APPLICATION_JSON).content(booking))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value(message));
        mvc.perform(post("/api/public/clinics/{slug}/appointments", clinicB.getSlug()).with(fromIp(clientIp))
                        .contentType(MediaType.APPLICATION_JSON).content(booking))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value(message));
    }

    @Test
    void publicProfileSerializesAvailabilityAndShiftTimes() throws Exception {
        mvc.perform(get("/api/public/clinics/{slug}", clinicB.getSlug()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value(clinicB.getName()))
                .andExpect(jsonPath("$.bookingAvailable").value(true))
                .andExpect(jsonPath("$.message").value(""))
                .andExpect(jsonPath("$.shifts[0].name").value("MORNING"))
                .andExpect(jsonPath("$.shifts[0].start").value("09:00:00"))
                .andExpect(jsonPath("$.shifts[0].end").value("13:00:00"))
                .andExpect(jsonPath("$.shifts[1].name").value("EVENING"))
                .andExpect(jsonPath("$.shifts[1].start").value("17:00:00"))
                .andExpect(jsonPath("$.shifts[1].end").value("21:00:00"));
    }

    @Test
    void createsTodaysSessionsForNewClinicWithoutChangingAnotherClinic() throws Exception {
        clinicA.setMaxPerShift(8);
        clinics.saveAndFlush(clinicA);
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));

        mvc.perform(get("/api/public/clinics/{slug}/sessions", clinicA.getSlug()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessions.length()").value(2))
                .andExpect(jsonPath("$.sessions[0].type").value("MORNING"))
                .andExpect(jsonPath("$.sessions[0].maxAppointments").value(8))
                .andExpect(jsonPath("$.sessions[1].type").value("EVENING"));
        mvc.perform(get("/api/public/clinics/{slug}", clinicA.getSlug()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingAvailable").value(true));
        mvc.perform(post("/api/public/clinics/{slug}/appointments", clinicA.getSlug())
                        .with(fromIp(clientIp)).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sessionId":"EVENING","patientName":"Patient","phone":"5550000000"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.session.sessionId").value(
                        sessions.findByClinic_IdAndDateAndType(clinicA.getId(), today, SessionType.EVENING)
                                .orElseThrow().getId().toString()));
        assertEquals(2, sessions.findPublicSessions(clinicA.getId(), today).size());
        assertEquals(1, sessions.findPublicSessions(clinicB.getId(), today).size());
        assertEquals(sessionB.getId(), sessions.findByClinic_IdAndDateAndType(
                clinicB.getId(), today, SessionType.EVENING).orElseThrow().getId());
    }

    @Test
    void concurrentRequestsCreateOnlyOneSessionPerShift() throws Exception {
        TransactionTemplate independent = new TransactionTemplate(transactions);
        independent.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        Clinic clinic = independent.execute(status -> {
            Clinic created = saveClinic();
            saveDoctor(created);
            return created;
        });
        var executor = Executors.newFixedThreadPool(8);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> results = new ArrayList<>();
        try {
            for (int i = 0; i < 8; i++) {
                results.add(executor.submit(() -> {
                    start.await();
                    publicClinicService.getClinic(clinic.getSlug());
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> result : results) {
                result.get();
            }
            Long count = independent.execute(status -> (long) sessions.findPublicSessions(
                    clinic.getId(), LocalDate.now(ZoneId.of("Asia/Kolkata"))).size());
            assertEquals(2L, count);
        } finally {
            executor.shutdownNow();
            independent.executeWithoutResult(status -> {
                jdbc.update("DELETE FROM clinic_session WHERE clinic_id = ?", clinic.getId());
                jdbc.update("DELETE FROM staff_user WHERE clinic_id = ?", clinic.getId());
                jdbc.update("DELETE FROM clinic WHERE id = ?", clinic.getId());
            });
        }
    }

    @Test
    void rateLimitIsSharedAcrossRoutesAndIpsHaveIndependentRollingWindows() throws Exception {
        for (int i = 0; i < 5; i++) {
            String path = i % 2 == 0 ? "/api/public/bookings" : "/api/public/clinics/any/appointments";
            mvc.perform(post(path).with(fromIp(clientIp)).contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(post("/api/public/bookings").with(fromIp(clientIp))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
        mvc.perform(post("/api/public/bookings").with(fromIp("2001:db8::ffff"))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());

        TransactionTemplate independent = new TransactionTemplate(transactions);
        independent.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        independent.executeWithoutResult(status -> jdbc.update("""
                UPDATE public_booking_rate_limit
                SET request_times[1] = clock_timestamp() - INTERVAL '61 seconds'
                WHERE client_ip = ?
                """, clientIp));
        mvc.perform(post("/api/public/clinics/any/appointments").with(fromIp(clientIp))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/public/bookings").with(fromIp(clientIp))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void simultaneousRateLimitChecksAllowOnlyFive() throws Exception {
        int count = 20;
        var executor = Executors.newFixedThreadPool(count);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        try {
            for (int i = 0; i < count; i++) {
                results.add(executor.submit(() -> {
                    start.await();
                    return rateLimiter.allow(clientIp);
                }));
            }
            start.countDown();
            int allowed = 0;
            for (Future<Boolean> result : results) {
                if (result.get()) {
                    allowed++;
                }
            }
            assertEquals(5, allowed);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void adminCreatesClinicWithSettingsAndValidatesSlug() throws Exception {
        StaffUser admin = new StaffUser();
        admin.setFullName("Admin");
        admin.setEmail(UUID.randomUUID() + "@example.test");
        admin.setPasswordHash("test");
        admin.setRole(StaffRole.SUPER_ADMIN);
        admin = staff.saveAndFlush(admin);
        String bearer = "Bearer " + jwtService.createToken(admin);
        String slug = "new-" + UUID.randomUUID();
        String body = """
                {"name":"New clinic","slug":"%s","plan":"MONTHLY",
                 "doctorName":"New doctor","doctorEmail":"%s@example.test","tempPassword":"password"}
                """.formatted(slug, UUID.randomUUID());
        var created = mvc.perform(post("/api/admin/clinics").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.messagingEnabled").value(false))
                .andExpect(jsonPath("$.appointmentsThisMonth").value(0))
                .andExpect(jsonPath("$.doctors[0].email").exists())
                .andExpect(jsonPath("$.doctors[0].password").doesNotExist())
                .andReturn();
        var createdJson = objectMapper.readTree(created.getResponse().getContentAsString());
        assertTrue(createdJson.has("address") && createdJson.get("address").isNull());
        assertTrue(createdJson.has("phone") && createdJson.get("phone").isNull());
        UUID clinicId = UUID.fromString(objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asText());
        Clinic clinic = clinics.findById(clinicId).orElseThrow();
        assertEquals(LocalTime.of(9, 0), clinic.getMorningStart());
        assertEquals(LocalTime.of(13, 0), clinic.getMorningEnd());
        assertEquals(LocalTime.of(17, 0), clinic.getEveningStart());
        assertEquals(LocalTime.of(21, 0), clinic.getEveningEnd());
        assertEquals(20, clinic.getMaxPerShift());
        assertEquals(15, clinic.getAvgMinutesPerPatient());
        assertEquals(LocalTime.MIDNIGHT, clinic.getBookingOpenTime());
        assertTrue(clinic.isBookingEnabled());
        assertTrue(staff.findAll().stream().anyMatch(user -> clinicId.equals(
                user.getClinic() == null ? null : user.getClinic().getId()) && user.getRole() == StaffRole.DOCTOR));
        mvc.perform(post("/api/admin/clinics").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/admin/clinics").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON).content(body.replace(slug, "Invalid_slug")))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/admin/clinics").header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].messagingEnabled").isBoolean())
                .andExpect(jsonPath("$[0].appointmentsThisMonth").isNumber());
    }

    @Test
    void adminCreatesClinicWithContactDetails() throws Exception {
        StaffUser admin = new StaffUser();
        admin.setFullName("Admin");
        admin.setEmail(UUID.randomUUID() + "@example.test");
        admin.setPasswordHash("test");
        admin.setRole(StaffRole.SUPER_ADMIN);
        admin = staff.saveAndFlush(admin);
        String bearer = "Bearer " + jwtService.createToken(admin);
        String slug = "contact-" + UUID.randomUUID();
        String body = """
                {"name":"New clinic","slug":"%s","plan":"MONTHLY",
                 "doctorName":"New doctor","doctorEmail":"%s@example.test","tempPassword":"password",
                 "address":"  123 Main Street  ","phone":"  +91 9876543210  "}
                """.formatted(slug, UUID.randomUUID());
        var created = mvc.perform(post("/api/admin/clinics").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.address").value("123 Main Street"))
                .andExpect(jsonPath("$.phone").value("+91 9876543210"))
                .andReturn();
        String id = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asText();
        var listed = mvc.perform(get("/api/admin/clinics").header("Authorization", bearer))
                .andExpect(status().isOk()).andReturn();
        var clinicList = objectMapper.readTree(listed.getResponse().getContentAsString());
        var matchingClinic = java.util.stream.StreamSupport.stream(clinicList.spliterator(), false)
                .filter(node -> node.get("id").asText().equals(id))
                .findFirst().orElseThrow();
        assertEquals("123 Main Street", matchingClinic.get("address").asText());
        assertEquals("+91 9876543210", matchingClinic.get("phone").asText());

        mvc.perform(post("/api/admin/clinics").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body.replace("  123 Main Street  ", "x".repeat(501))))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/admin/clinics").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body.replace("  +91 9876543210  ", "1".repeat(31))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void adminClinicResponsesIncludeExistingContactDetails() throws Exception {
        clinicA.setAddress("123 Main Street");
        clinicA.setPhone("+91 9876543210");
        clinics.saveAndFlush(clinicA);
        StaffUser admin = new StaffUser();
        admin.setFullName("Admin");
        admin.setEmail(UUID.randomUUID() + "@example.test");
        admin.setPasswordHash("test");
        admin.setRole(StaffRole.SUPER_ADMIN);
        admin = staff.saveAndFlush(admin);
        String bearer = "Bearer " + jwtService.createToken(admin);

        var listed = mvc.perform(get("/api/admin/clinics").header("Authorization", bearer))
                .andExpect(status().isOk()).andReturn();
        var clinicList = objectMapper.readTree(listed.getResponse().getContentAsString());
        var matchingClinic = java.util.stream.StreamSupport.stream(clinicList.spliterator(), false)
                .filter(node -> node.get("id").asText().equals(clinicA.getId().toString()))
                .findFirst().orElseThrow();
        assertEquals("123 Main Street", matchingClinic.get("address").asText());
        assertEquals("+91 9876543210", matchingClinic.get("phone").asText());

        mvc.perform(patch("/api/admin/clinics/{id}/status", clinicA.getId())
                        .header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SUSPENDED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.address").value("123 Main Street"))
                .andExpect(jsonPath("$.phone").value("+91 9876543210"));
    }

    @Test
    void superAdminListsAndUpdatesSelectedDoctorCredentials() throws Exception {
        StaffUser admin = new StaffUser();
        admin.setFullName("Admin");
        admin.setEmail(UUID.randomUUID() + "@example.test");
        admin.setPasswordHash("test");
        admin.setRole(StaffRole.SUPER_ADMIN);
        admin = staff.saveAndFlush(admin);
        String bearer = "Bearer " + jwtService.createToken(admin);
        StaffUser secondDoctor = saveDoctor(clinicA);
        String oldEmail = doctorA.getEmail();
        doctorA.setPasswordHash(passwordEncoder.encode("old-password"));
        staff.saveAndFlush(doctorA);
        String newEmail = UUID.randomUUID() + "@example.test";
        String update = "{\"email\":\"" + newEmail + "\",\"password\":\"new-password\"}";

        var listed = mvc.perform(get("/api/admin/clinics").header("Authorization", bearer))
                .andExpect(status().isOk()).andReturn();
        var clinicList = objectMapper.readTree(listed.getResponse().getContentAsString());
        var matchingClinic = java.util.stream.StreamSupport.stream(clinicList.spliterator(), false)
                .filter(node -> node.get("id").asText().equals(clinicA.getId().toString()))
                .findFirst().orElseThrow();
        var doctorIds = matchingClinic.get("doctors").findValuesAsText("id");
        assertEquals(2, doctorIds.size());
        assertTrue(doctorIds.contains(doctorA.getId().toString()));
        assertTrue(doctorIds.contains(secondDoctor.getId().toString()));
        var responseBody = listed.getResponse().getContentAsString();
        assertTrue(responseBody.contains(oldEmail));
        assertTrue(!responseBody.contains("password"));

        mvc.perform(patch("/api/admin/clinics/{clinic}/doctors/{doctor}", clinicA.getId(), doctorA.getId())
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON).content(update))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/clinics").header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/api/admin/clinics/{clinic}/doctors/{doctor}", clinicB.getId(), doctorA.getId())
                        .header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(update))
                .andExpect(status().isNotFound());
        mvc.perform(patch("/api/admin/clinics/{clinic}/doctors/{doctor}", clinicA.getId(), admin.getId())
                        .header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(update))
                .andExpect(status().isNotFound());
        mvc.perform(patch("/api/admin/clinics/{clinic}/doctors/{doctor}", clinicA.getId(), doctorA.getId())
                        .header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + secondDoctor.getEmail() + "\"}"))
                .andExpect(status().isBadRequest());
        for (String invalid : List.of("{}", "{\"password\":\" \"}", "{\"email\":\"\"}",
                "{\"password\":\"" + "é".repeat(37) + "\"}")) {
            mvc.perform(patch("/api/admin/clinics/{clinic}/doctors/{doctor}", clinicA.getId(), doctorA.getId())
                            .header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(invalid))
                    .andExpect(status().isBadRequest());
        }

        mvc.perform(patch("/api/admin/clinics/{clinic}/doctors/{doctor}", clinicA.getId(), doctorA.getId())
                        .header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(update))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(newEmail))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
        assertTrue(passwordEncoder.matches("new-password", staff.findById(doctorA.getId()).orElseThrow().getPasswordHash()));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + oldEmail + "\",\"password\":\"old-password\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + newEmail + "\",\"password\":\"new-password\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.role").value("DOCTOR"));
        mvc.perform(patch("/api/admin/clinics/{clinic}/doctors/{doctor}", clinicA.getId(), doctorA.getId())
                        .header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"another-password\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.email").value(newEmail));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + newEmail + "\",\"password\":\"another-password\"}"))
                .andExpect(status().isOk());
        String finalEmail = UUID.randomUUID() + "@example.test";
        mvc.perform(patch("/api/admin/clinics/{clinic}/doctors/{doctor}", clinicA.getId(), doctorA.getId())
                        .header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + finalEmail + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.email").value(finalEmail));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + finalEmail + "\",\"password\":\"another-password\"}"))
                .andExpect(status().isOk());
        assertEquals(secondDoctor.getEmail(), staff.findById(secondDoctor.getId()).orElseThrow().getEmail());
    }

    @Test
    void clinicAndSettingsRollBackIfDoctorCreationFails() {
        String slug = "rollback-" + UUID.randomUUID();
        CreateAdminClinicRequest request = new CreateAdminClinicRequest(
                "Clinic", slug, "MONTHLY", null, "x".repeat(151),
                UUID.randomUUID() + "@example.test", "password", null, null, null, null);
        TransactionTemplate independent = new TransactionTemplate(transactions);
        independent.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        assertThrows(DataIntegrityViolationException.class,
                () -> independent.executeWithoutResult(status -> adminClinicService.createClinic(request)));
        assertTrue(clinics.findBySlug(slug).isEmpty());
    }

    @Test
    void loginSerializesClinicAndSuperAdminFields() throws Exception {
        doctorA.setPasswordHash(passwordEncoder.encode("password"));
        staff.saveAndFlush(doctorA);
        clinicA.setStatus("EXPIRED");
        clinicA.setPlanExpiryDate(LocalDate.now(ZoneId.of("Asia/Kolkata")).minusDays(1));
        clinics.saveAndFlush(clinicA);
        var login = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"password"}
                                """.formatted(doctorA.getEmail())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("DOCTOR"))
                .andExpect(jsonPath("$.doctorName").value(doctorA.getFullName()))
                .andExpect(jsonPath("$.clinicId").value(clinicA.getId().toString()))
                .andExpect(jsonPath("$.clinicName").value(clinicA.getName()))
                .andExpect(jsonPath("$.clinicSlug").value(clinicA.getSlug()))
                .andExpect(jsonPath("$.planExpired").value(true))
                .andExpect(jsonPath("$.daysLeft").value(-1))
                .andReturn();
        var loginJson = objectMapper.readTree(login.getResponse().getContentAsString());
        assertEquals(loginJson.get("token").asText(), loginJson.get("accessToken").asText());
        assertEquals("Bearer", loginJson.get("tokenType").asText());
        assertTrue(loginJson.get("expiresIn").isNumber());

        StaffUser admin = new StaffUser();
        admin.setFullName("Admin");
        admin.setEmail(UUID.randomUUID() + "@example.test");
        admin.setPasswordHash(passwordEncoder.encode("password"));
        admin.setRole(StaffRole.SUPER_ADMIN);
        staff.saveAndFlush(admin);
        var superLogin = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"password"}
                                """.formatted(admin.getEmail())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("SUPER_ADMIN"))
                .andReturn();
        var json = objectMapper.readTree(superLogin.getResponse().getContentAsString());
        for (String field : List.of("doctorName", "clinicId", "clinicName", "clinicSlug", "planExpired", "daysLeft")) {
            assertTrue(json.has(field) && json.get(field).isNull(), field);
        }
    }

    private RequestPostProcessor fromIp(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }

    @Test
    void databaseRejectsSessionWithAnotherClinicsDoctor() {
        sessionB.setDoctor(doctorA);
        assertThrows(DataIntegrityViolationException.class, () -> sessions.saveAndFlush(sessionB));
    }

    @Test
    void databaseRejectsBookingWithAnotherClinicsSession() {
        Booking booking = new Booking();
        booking.setClinic(clinicA);
        booking.setSession(sessionB);
        booking.setTokenNo(1);
        booking.setQueueOrder(10);
        booking.setPatientName("Patient");
        booking.setPhone("5550000000");
        booking.setStatus(BookingState.BOOKED);
        booking.setSource(BookingSource.ONLINE);
        assertThrows(DataIntegrityViolationException.class, () -> bookings.saveAndFlush(booking));
    }

    private Clinic saveClinic() {
        Clinic clinic = new Clinic();
        clinic.setName("Test clinic");
        clinic.setSlug("test-" + UUID.randomUUID());
        return clinics.saveAndFlush(clinic);
    }

    private StaffUser saveDoctor(Clinic clinic) {
        StaffUser doctor = new StaffUser();
        doctor.setClinic(clinic);
        doctor.setFullName("Test doctor");
        doctor.setEmail(UUID.randomUUID() + "@example.test");
        doctor.setPasswordHash("test");
        doctor.setRole(StaffRole.DOCTOR);
        return staff.saveAndFlush(doctor);
    }
}
