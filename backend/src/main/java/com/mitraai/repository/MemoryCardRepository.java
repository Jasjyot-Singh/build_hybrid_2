package com.mitraai.repository;

import com.mitraai.entity.MemoryCard;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface MemoryCardRepository extends JpaRepository<MemoryCard, String> {
    List<MemoryCard> findByPatientIdOrderByCreatedAtDesc(String patientId);
}

