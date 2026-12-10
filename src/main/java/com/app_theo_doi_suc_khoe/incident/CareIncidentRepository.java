package com.app_theo_doi_suc_khoe.incident;
import org.springframework.data.jpa.repository.*;import java.util.*;
public interface CareIncidentRepository extends JpaRepository<CareIncident,UUID>,JpaSpecificationExecutor<CareIncident>{Optional<CareIncident> findByIdAndProfileId(UUID id,UUID profileId);}
