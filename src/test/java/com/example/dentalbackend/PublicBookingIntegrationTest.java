package com.example.dentalbackend;

import com.example.dentalbackend.dto.CreatePublicBookingRequest;
import com.example.dentalbackend.dto.PublicBookingResponse;
import com.example.dentalbackend.dto.PublicBookingStatusResponse;
import com.example.dentalbackend.entity.BookingState;
import com.example.dentalbackend.entity.BookingStatus;
import com.example.dentalbackend.entity.Clinic;
import com.example.dentalbackend.entity.ClinicSession;
import com.example.dentalbackend.entity.SessionType;
import com.example.dentalbackend.entity.StaffRole;
import com.example.dentalbackend.entity.StaffUser;
import com.example.dentalbackend.repository.BookingRepository;
import com.example.dentalbackend.repository.ClinicRepository;
import com.example.dentalbackend.repository.ClinicSessionRepository;
import com.example.dentalbackend.repository.StaffUserRepository;
import com.example.dentalbackend.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PublicBookingIntegrationTest {

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void configureDatabase(DynamicPropertyRegistry registry) {
        registry.add("app.jwt.secret", () -> java.util.Base64.getEncoder().encodeToString(
                "test-secret-with-more-than-32-bytes-for-hmac".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private ClinicRepository clinicRepository;

    @Autowired
    private ClinicSessionRepository clinicSessionRepository;

    @Autowired
    private StaffUserRepository staffUserRepository;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private Clock clock;

    @LocalServerPort
    private int port;

    private UUID sessionId;
    private LocalDate sessionDate;
    private String staffToken;

    @BeforeEach
    void createOpenSessionWithFiveSlots() {
        when(clock.instant()).thenAnswer(invocation -> Instant.now());
        jdbc.update("DELETE FROM public_booking_rate_limit");
        bookingRepository.deleteAll();
        clinicSessionRepository.deleteAll();
        staffUserRepository.deleteAll();
        clinicRepository.deleteAll();

        Clinic clinic = new Clinic();
        clinic.setName("Concurrency Test Clinic");
        clinic.setSlug("demo-dental");
        clinic = clinicRepository.save(clinic);

        StaffUser doctor = new StaffUser();
        doctor.setClinic(clinic);
        doctor.setFullName("Test Doctor");
        doctor.setEmail(UUID.randomUUID() + "@test.local");
        doctor.setPasswordHash("test-password-hash");
        doctor.setRole(StaffRole.DOCTOR);
        doctor = staffUserRepository.save(doctor);
        staffToken = jwtService.createToken(doctor);

        ClinicSession session = new ClinicSession();
        session.setClinic(clinic);
        session.setDoctor(doctor);
        session.setType(SessionType.EVENING);
        sessionDate = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        session.setDate(sessionDate);
        session.setStartTime(LocalTime.of(9, 0));
        session.setEndTime(LocalTime.of(13, 0));
        session.setMaxAppointments(5);
        session.setBookingOpensAt(Instant.now().minusSeconds(60));
        session.setBookingStatus(BookingStatus.OPEN);
        session.setAvgMinutes(15);
        sessionId = clinicSessionRepository.save(session).getId();
    }

    @Test
    void staffCanReopenMorningAfterNoonUntilAllSlotsAreBooked() throws Exception {
        Instant noon = sessionDate.atTime(12, 0).atZone(ZoneId.of("Asia/Kolkata")).toInstant();
        when(clock.instant()).thenReturn(noon);
        ClinicSession session = clinicSessionRepository.findById(sessionId).orElseThrow();
        session.setType(SessionType.MORNING);
        session.setMaxAppointments(1);
        session.setBookingOpensAt(noon.minusSeconds(60));
        clinicSessionRepository.saveAndFlush(session);
        ClinicSession evening = new ClinicSession();
        evening.setClinic(session.getClinic());
        evening.setDoctor(session.getDoctor());
        evening.setType(SessionType.EVENING);
        evening.setDate(sessionDate);
        evening.setStartTime(LocalTime.of(17, 0));
        evening.setEndTime(LocalTime.of(21, 0));
        evening.setMaxAppointments(20);
        evening.setAvgMinutes(15);
        evening.setBookingOpensAt(noon.minusSeconds(60));
        evening.setBookingStatus(BookingStatus.PAUSED);
        clinicSessionRepository.saveAndFlush(evening);

        String path = "/api/clinics/demo-dental/sessions/MORNING/status";
        String booking = """
                {"sessionId":"MORNING","patientName":"Patient","phone":"5550000000"}
                """;
        mockMvc.perform(get("/api/public/clinics/demo-dental/sessions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessions[0].bookingStatus").value("CLOSED"));
        mockMvc.perform(post("/api/public/bookings").contentType(MediaType.APPLICATION_JSON).content(booking))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch(path).contentType(MediaType.APPLICATION_JSON).content("{\"action\":\"Open\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(patch(path).header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"action\":\"Open\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingStatus").value("OPEN"));
        mockMvc.perform(get("/api/public/clinics/demo-dental/sessions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessions[0].bookingStatus").value("OPEN"))
                .andExpect(jsonPath("$.sessions[0].morningBookingOverride").doesNotExist());
        mockMvc.perform(post("/api/public/bookings").contentType(MediaType.APPLICATION_JSON).content(booking))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/public/bookings").contentType(MediaType.APPLICATION_JSON).content(booking))
                .andExpect(status().isForbidden());
    }

    @Test
    void newlyCreatedClinicGetsItsOwnDailySessions() throws Exception {
        Instant morning = sessionDate.atTime(10, 0).atZone(ZoneId.of("Asia/Kolkata")).toInstant();
        when(clock.instant()).thenReturn(morning);
        Clinic clinic = new Clinic();
        clinic.setName("New Clinic");
        clinic.setSlug("new-clinic");
        clinic.setMaxPerShift(8);
        clinic = clinicRepository.saveAndFlush(clinic);
        StaffUser doctor = new StaffUser();
        doctor.setClinic(clinic);
        doctor.setFullName("New Doctor");
        doctor.setEmail(UUID.randomUUID() + "@test.local");
        doctor.setPasswordHash("test-password-hash");
        doctor.setRole(StaffRole.DOCTOR);
        staffUserRepository.saveAndFlush(doctor);

        mockMvc.perform(get("/api/public/clinics/new-clinic/sessions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessions.length()").value(2))
                .andExpect(jsonPath("$.sessions[0].type").value("MORNING"))
                .andExpect(jsonPath("$.sessions[0].maxAppointments").value(8))
                .andExpect(jsonPath("$.sessions[1].type").value("EVENING"));
        mockMvc.perform(get("/api/public/clinics/new-clinic"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingAvailable").value(true));
        assertEquals(2, clinicSessionRepository.findPublicSessions(clinic.getId(), sessionDate).size());
        assertEquals(1, clinicSessionRepository.findPublicSessions(
                clinicRepository.findBySlug("demo-dental").orElseThrow().getId(), sessionDate).size());
    }

    @Test
    void concurrentRequestsOnlyBookAvailableSlotsWithConsecutiveTokens() throws Exception {
        int requestCount = 20;
        ExecutorService executor = Executors.newFixedThreadPool(requestCount);
        CountDownLatch ready = new CountDownLatch(requestCount);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<ResponseEntity<PublicBookingResponse>>> futures = new ArrayList<>();

        try {
            for (int i = 0; i < requestCount; i++) {
                int requestNumber = i;
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    CreatePublicBookingRequest request = new CreatePublicBookingRequest(
                            sessionId.toString(),
                            "Patient " + requestNumber,
                            "555000" + requestNumber,
                            null
                    );
                    return restTemplate.postForEntity(
                            "http://localhost:" + port + "/api/public/bookings",
                            request,
                            PublicBookingResponse.class
                    );
                }));
            }

            ready.await();
            start.countDown();

            List<PublicBookingResponse> successfulBookings = new ArrayList<>();
            int rateLimitedCount = 0;
            for (Future<ResponseEntity<PublicBookingResponse>> future : futures) {
                ResponseEntity<PublicBookingResponse> response = future.get();
                if (response.getStatusCode() == HttpStatus.CREATED) {
                    assertNotNull(response.getBody());
                    successfulBookings.add(response.getBody());
                } else if (response.getStatusCode() == HttpStatus.TOO_MANY_REQUESTS) {
                    rateLimitedCount++;
                }
            }

            assertEquals(5, successfulBookings.size());
            assertEquals(15, rateLimitedCount);
            assertEquals(
                    5,
                    successfulBookings.stream()
                            .map(PublicBookingResponse::bookingId)
                            .distinct()
                            .count()
            );
            assertEquals(
                    List.of(1, 2, 3, 4, 5),
                    successfulBookings.stream()
                            .map(PublicBookingResponse::tokenNo)
                            .sorted()
                            .toList()
            );
            assertEquals(5, bookingRepository.count());

            PublicBookingResponse fifthBooking = successfulBookings.stream()
                    .filter(booking -> booking.tokenNo() == 5)
                    .findFirst()
                    .orElseThrow();
            ResponseEntity<PublicBookingStatusResponse> statusResponse = restTemplate.getForEntity(
                    "http://localhost:" + port + "/api/public/bookings/" + fifthBooking.bookingId(),
                    PublicBookingStatusResponse.class
            );
            assertEquals(HttpStatus.OK, statusResponse.getStatusCode());
            assertNotNull(statusResponse.getBody());
            assertEquals(5, statusResponse.getBody().token());
            assertEquals(BookingState.BOOKED, statusResponse.getBody().status());
            assertNull(statusResponse.getBody().currentServingToken());
            assertEquals(4, statusResponse.getBody().patientsAhead());
            assertEquals(
                    LocalDateTime.of(sessionDate, LocalTime.of(10, 0)),
                    statusResponse.getBody().estimatedTime()
            );
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void acceptsSessionTypeAsSessionIdForDemoClinic() {
        CreatePublicBookingRequest request = new CreatePublicBookingRequest(
                "EVENING",
                "Alias Patient",
                "5550009999",
                "12 Example Street"
        );

        ResponseEntity<PublicBookingResponse> response = restTemplate.postForEntity(
                "http://localhost:" + port + "/api/public/bookings",
                request,
                PublicBookingResponse.class
        );

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(1, response.getBody().tokenNo());
        assertNotNull(response.getBody().session());
        assertEquals(sessionId, response.getBody().session().sessionId());
        assertEquals(SessionType.EVENING, response.getBody().session().type());
        assertEquals(sessionDate, response.getBody().session().date());
        assertEquals(LocalTime.of(9, 0), response.getBody().session().startTime());
        assertEquals(LocalTime.of(13, 0), response.getBody().session().endTime());
        assertEquals(
                "12 Example Street",
                bookingRepository.findById(response.getBody().bookingId()).orElseThrow().getAddress()
        );
    }

    @Test
    void opensScheduledSessionWhenBookingOpeningTimeHasPassed() {
        ClinicSession session = clinicSessionRepository.findById(sessionId).orElseThrow();
        session.setBookingStatus(BookingStatus.SCHEDULED);
        clinicSessionRepository.saveAndFlush(session);

        CreatePublicBookingRequest request = new CreatePublicBookingRequest(
                sessionId.toString(),
                "Scheduled Patient",
                "5550008888",
                null
        );

        ResponseEntity<PublicBookingResponse> response = restTemplate.postForEntity(
                "http://localhost:" + port + "/api/public/bookings",
                request,
                PublicBookingResponse.class
        );

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertEquals(
                BookingStatus.OPEN,
                clinicSessionRepository.findById(sessionId).orElseThrow().getBookingStatus()
        );
    }
}
