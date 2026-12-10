package com.app_theo_doi_suc_khoe.shift;

import org.springframework.data.jpa.repository.*;
import java.time.Instant;
import java.util.*;

public interface CareShiftRepository extends JpaRepository<CareShift, UUID>, JpaSpecificationExecutor<CareShift> {
    Optional<CareShift> findByIdAndProfileId(UUID id, UUID profileId);

    @Query("select count(s) from CareShift s where s.profileId = :profileId and s.startsAt < :endsAt "
            + "and s.endsAt > :startsAt and s.id <> :excludedId")
    long countOverlapping(UUID profileId, Instant startsAt, Instant endsAt, UUID excludedId);

    @Query("select count(s) from CareShift s where s.profileId = :profileId and s.assigneeId = :userId "
            + "and (s.endsAt > :now or exists (select h.id from CareHandover h where h.acceptedAt is null "
            + "and (h.sourceShiftId = s.id or h.targetShiftId = s.id)))")
    long countOutstanding(UUID profileId, UUID userId, Instant now);
}
