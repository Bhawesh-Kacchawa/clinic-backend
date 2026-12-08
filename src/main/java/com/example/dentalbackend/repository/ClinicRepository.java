package com.example.dentalbackend.repository;

import com.example.dentalbackend.entity.Clinic;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface ClinicRepository extends JpaRepository<Clinic, UUID> {

    Optional<Clinic> findBySlug(String slug);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select clinic from Clinic clinic where clinic.id = :id")
    Optional<Clinic> findByIdForUpdate(@Param("id") UUID id);

    boolean existsBySlug(String slug);
}
