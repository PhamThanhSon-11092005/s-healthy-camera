package com.app_theo_doi_suc_khoe.incident;
import org.springframework.data.jpa.repository.*;import java.util.*;
public interface IncidentEvidenceRepository extends JpaRepository<IncidentEvidence,UUID>{List<IncidentEvidence> findByIncidentId(UUID incidentId);Optional<IncidentEvidence> findByIncidentIdAndDocumentId(UUID incidentId,UUID documentId);}
