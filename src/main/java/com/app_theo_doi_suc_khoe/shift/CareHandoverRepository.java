package com.app_theo_doi_suc_khoe.shift;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;

public interface CareHandoverRepository extends JpaRepository<CareHandover, UUID> {
    Optional<CareHandover> findBySourceShiftIdAndProfileId(UUID sourceShiftId, UUID profileId);
    boolean existsBySourceShiftIdOrTargetShiftId(UUID sourceShiftId, UUID targetShiftId);
}
