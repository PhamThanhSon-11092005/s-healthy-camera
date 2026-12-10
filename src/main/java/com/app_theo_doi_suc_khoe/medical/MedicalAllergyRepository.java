package com.app_theo_doi_suc_khoe.medical;
import org.springframework.data.jpa.repository.*; import java.util.*;
public interface MedicalAllergyRepository extends JpaRepository<MedicalAllergy,UUID> {
 Optional<MedicalAllergy> findByIdAndProfileId(UUID id,UUID profileId);
 List<MedicalAllergy> findByProfileIdOrderByCreatedAtDesc(UUID profileId);
}
