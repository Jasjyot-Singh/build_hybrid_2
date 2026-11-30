package com.mitraai.repository;

import com.mitraai.entity.HouseholdObject;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface HouseholdObjectRepository extends JpaRepository<HouseholdObject, String> {
    List<HouseholdObject> findByPatientId(String patientId);
}

