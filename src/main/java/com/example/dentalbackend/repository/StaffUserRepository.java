package com.example.dentalbackend.repository;

import com.example.dentalbackend.entity.StaffRole;
import com.example.dentalbackend.entity.StaffUser;
import com.example.dentalbackend.security.StaffPrincipal;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StaffUserRepository extends JpaRepository<StaffUser, UUID> {

    Optional<StaffUser> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    Optional<StaffUser> findByIdAndClinic_IdAndActiveTrue(UUID id, UUID clinicId);

    List<StaffUser> findByClinic_IdAndRoleOrderByFullNameAscIdAsc(UUID clinicId, StaffRole role);

    Optional<StaffUser> findFirstByClinic_IdAndRoleAndActiveTrueOrderByFullNameAscIdAsc(UUID clinicId, StaffRole role);

    Optional<StaffUser> findByIdAndClinic_IdAndRole(UUID id, UUID clinicId, StaffRole role);

    @Query("""
            select new com.example.dentalbackend.security.StaffPrincipal(user.id, clinic.id, user.role)
            from StaffUser user left join user.clinic clinic
            where user.id = :id and user.active = true
            """)
    Optional<StaffPrincipal> findActivePrincipal(@Param("id") UUID id);
}
