package com.mitraai.repository;

import com.mitraai.entity.Landmark;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface LandmarkRepository extends JpaRepository<Landmark, String> {
    List<Landmark> findByPatientIdOrderByOrderFromHomeAsc(String patientId);
}

