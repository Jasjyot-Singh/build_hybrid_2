package com.mitraai.repository;

import com.mitraai.entity.RoutineTask;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface RoutineTaskRepository extends JpaRepository<RoutineTask, String> {
    List<RoutineTask> findByPatientIdOrderByScheduledTimeAsc(String patientId);
}

