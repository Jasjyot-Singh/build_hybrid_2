package com.mitraai.repository;

import com.mitraai.entity.CaregiverVoiceNote;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface CaregiverVoiceNoteRepository extends JpaRepository<CaregiverVoiceNote, String> {
    List<CaregiverVoiceNote> findByPatientIdOrderByCreatedAtDesc(String patientId);
}

