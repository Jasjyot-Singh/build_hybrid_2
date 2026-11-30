package com.mitraai.repository;

import com.mitraai.entity.FamilyMember;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface FamilyMemberRepository extends JpaRepository<FamilyMember, String> {
    List<FamilyMember> findByPatientId(String patientId);
}

