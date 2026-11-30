package com.mitraai.repository;

import com.mitraai.entity.HybridGuardrailConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface HybridGuardrailConfigRepository extends JpaRepository<HybridGuardrailConfig, String> {
    Optional<HybridGuardrailConfig> findByPatientId(String patientId);
}

