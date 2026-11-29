package com.example.dentalbackend.security;

import com.example.dentalbackend.exception.NotFoundException;

import java.util.Objects;
import java.util.UUID;

public final class TenantContext {

    private static final ThreadLocal<UUID> CURRENT = new ThreadLocal<>();

    private TenantContext() {
    }
    public static UUID requireClinicId() {
        UUID clinicId = CURRENT.get();
        if (clinicId == null) {
            throw new IllegalStateException("Clinic context is not set.");
        }
        return clinicId;
    }

    public static Scope use(UUID clinicId) {
        UUID previous = CURRENT.get();
        CURRENT.set(Objects.requireNonNull(clinicId, "clinicId"));
        return () -> {
            if (previous == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(previous);
            }

        };
    }

    public static void verifyClinicId(UUID clinicId) {
        if (!requireClinicId().equals(clinicId)) {
            throw new NotFoundException("Clinic not found.");
        }
    }

    public interface Scope extends AutoCloseable {
        @Override
        void close();
    }
}
