package com.app_theo_doi_suc_khoe.diary;

import org.springframework.data.jpa.repository.*;
import java.util.*;

public interface CareDiaryRepository extends JpaRepository<CareDiaryEntry, UUID>, JpaSpecificationExecutor<CareDiaryEntry> {
    Optional<CareDiaryEntry> findByIdAndProfileId(UUID id, UUID profileId);
}
