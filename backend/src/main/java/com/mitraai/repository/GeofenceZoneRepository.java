package com.mitraai.repository;

import com.mitraai.entity.GeofenceZone;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface GeofenceZoneRepository extends JpaRepository<GeofenceZone, String> {
    List<GeofenceZone> findByPatientIdAndActiveTrue(String patientId);
}

