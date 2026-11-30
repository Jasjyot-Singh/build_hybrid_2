package com.mitraai.repository;

import com.mitraai.entity.AlertEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface AlertEventRepository extends JpaRepository<AlertEvent, String> {
    List<AlertEvent> findByPatientIdOrderByCreatedAtDesc(String patientId);
}

