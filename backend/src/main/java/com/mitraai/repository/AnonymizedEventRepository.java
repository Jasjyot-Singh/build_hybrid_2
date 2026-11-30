package com.mitraai.repository;

import com.mitraai.entity.AnonymizedEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface AnonymizedEventRepository extends JpaRepository<AnonymizedEvent, String> {
    List<AnonymizedEvent> findByPatientIdOrderByOccurredAtDesc(String patientId);
}

