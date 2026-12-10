package com.example.dentalbackend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

@Entity
@Table(name = "clinic", uniqueConstraints = {
        @UniqueConstraint(name = "uk_clinic_slug", columnNames = "slug")
})
@Getter
@Setter
@NoArgsConstructor
public class Clinic {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(nullable = false, length = 100)
    private String slug;

    @Column(length = 500)
    private String address;

    @Column(length = 30)
    private String phone;

    @Column(name = "logo_url", length = 1000)
    private String logoUrl;

    @Column(nullable = false, length = 20)
    private String status = "ACTIVE";

    @Column(nullable = false, length = 50)
    private String plan = "FREE";

    @Column(name = "plan_expiry_date")
    private LocalDate planExpiryDate;

    @Column(name = "messaging_enabled", nullable = false)
    private boolean messagingEnabled;

    @Column(name = "morning_start", nullable = false)
    private LocalTime morningStart = LocalTime.of(9, 0);

    @Column(name = "morning_end", nullable = false)
    private LocalTime morningEnd = LocalTime.of(13, 0);

    @Column(name = "evening_start", nullable = false)
    private LocalTime eveningStart = LocalTime.of(17, 0);

    @Column(name = "evening_end", nullable = false)
    private LocalTime eveningEnd = LocalTime.of(21, 0);

    @Column(name = "max_per_shift", nullable = false)
    private int maxPerShift = 20;

    @Column(name = "morning_max_per_shift", nullable = false)
    private int morningMaxPerShift = 20;

    @Column(name = "evening_max_per_shift", nullable = false)
    private int eveningMaxPerShift = 20;

    @Column(name = "avg_minutes_per_patient", nullable = false)
    private int avgMinutesPerPatient = 15;

    @Column(name = "booking_open_time", nullable = false)
    private LocalTime bookingOpenTime = LocalTime.MIDNIGHT;

    @Column(name = "booking_enabled", nullable = false)
    private boolean bookingEnabled = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    private void onCreate() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    private void onUpdate() {
        updatedAt = Instant.now();
    }
}
