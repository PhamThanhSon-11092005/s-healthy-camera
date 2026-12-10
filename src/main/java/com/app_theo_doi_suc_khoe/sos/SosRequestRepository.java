package com.app_theo_doi_suc_khoe.sos;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import java.util.*;

public interface SosRequestRepository extends JpaRepository<SosRequest, UUID> {
    Page<SosRequest> findByProfileId(UUID profileId, Pageable pageable);
    Page<SosRequest> findByProfileIdAndStatus(UUID profileId, SosRequest.Status status, Pageable pageable);
    Optional<SosRequest> findByIdAndProfileId(UUID id, UUID profileId);
    Optional<SosRequest> findByProfileIdAndRequestedByAndSubmissionId(UUID profileId, UUID requestedBy, UUID submissionId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from SosRequest s where s.id = :id and s.profileId = :profileId")
    Optional<SosRequest> lockByIdAndProfileId(UUID id, UUID profileId);
}
