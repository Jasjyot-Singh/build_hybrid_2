package com.mitraai.repository;

import com.mitraai.entity.MedicationLog;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface MedicationLogRepository extends JpaRepository<MedicationLog, String> {
    List<MedicationLog> findByPatientIdOrderByTakenAtDesc(String patientId);
}

