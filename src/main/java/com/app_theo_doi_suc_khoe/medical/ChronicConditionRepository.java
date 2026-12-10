package com.app_theo_doi_suc_khoe.medical;
import org.springframework.data.jpa.repository.*; import java.util.*;
public interface ChronicConditionRepository extends JpaRepository<ChronicCondition,UUID> {
 Optional<ChronicCondition> findByIdAndProfileId(UUID id,UUID profileId);
 List<ChronicCondition> findByProfileIdOrderByCreatedAtDesc(UUID profileId);
}
