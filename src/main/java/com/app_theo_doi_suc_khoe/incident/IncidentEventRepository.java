package com.app_theo_doi_suc_khoe.incident;
import org.springframework.data.jpa.repository.*;import java.util.*;
public interface IncidentEventRepository extends JpaRepository<IncidentEvent,UUID>{org.springframework.data.domain.Page<IncidentEvent> findByIncidentId(UUID incidentId,org.springframework.data.domain.Pageable page);}
