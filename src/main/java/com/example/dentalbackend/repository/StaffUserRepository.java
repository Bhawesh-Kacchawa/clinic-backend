package com.example.dentalbackend.repository;

import com.example.dentalbackend.entity.StaffUser;
import com.example.dentalbackend.security.StaffPrincipal;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface StaffUserRepository extends JpaRepository<StaffUser, UUID> {

    Optional<StaffUser> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    Optional<StaffUser> findByIdAndClinic_IdAndActiveTrue(UUID id, UUID clinicId);

    @Query("""
            select new com.example.dentalbackend.security.StaffPrincipal(user.id, clinic.id, user.role)
            from StaffUser user left join user.clinic clinic
            where user.id = :id and user.active = true
            """)
    Optional<StaffPrincipal> findActivePrincipal(@Param("id") UUID id);
}
