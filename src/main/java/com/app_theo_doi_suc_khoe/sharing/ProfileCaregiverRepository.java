package com.app_theo_doi_suc_khoe.sharing;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;

public interface ProfileCaregiverRepository extends JpaRepository<ProfileCaregiver, UUID> {
    boolean existsByProfileIdAndUserId(UUID profileId, UUID userId);
    List<ProfileCaregiver> findByProfileIdOrderByCreatedAtAsc(UUID profileId);
    Optional<ProfileCaregiver> findByProfileIdAndUserId(UUID profileId, UUID userId);
}
