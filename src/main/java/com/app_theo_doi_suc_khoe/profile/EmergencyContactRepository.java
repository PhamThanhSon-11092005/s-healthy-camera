package com.app_theo_doi_suc_khoe.profile;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;

public interface EmergencyContactRepository extends JpaRepository<EmergencyContact, UUID> {
    List<EmergencyContact> findByProfileIdOrderByPriorityAscCreatedAtAsc(UUID profileId);
    Optional<EmergencyContact> findByIdAndProfileId(UUID id, UUID profileId);
}
