package com.app_theo_doi_suc_khoe.medical;
import org.springframework.data.jpa.repository.*; import java.util.*;
public interface MedicalHistoryRepository extends JpaRepository<MedicalHistory,UUID> {
 Optional<MedicalHistory> findByIdAndProfileId(UUID id,UUID profileId);
 List<MedicalHistory> findByProfileIdOrderByCreatedAtDesc(UUID profileId);
}
