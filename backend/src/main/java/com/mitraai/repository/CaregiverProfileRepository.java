package com.mitraai.repository;

import com.mitraai.entity.CaregiverProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface CaregiverProfileRepository extends JpaRepository<CaregiverProfile, String> {
    List<CaregiverProfile> findByPatientIdOrderByPrimaryContactDescFullNameAsc(String patientId);
}

