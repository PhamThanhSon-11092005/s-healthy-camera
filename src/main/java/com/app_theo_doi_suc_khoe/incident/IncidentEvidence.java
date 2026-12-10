package com.app_theo_doi_suc_khoe.incident;
import com.app_theo_doi_suc_khoe.common.BaseEntity;import jakarta.persistence.*;import lombok.*;import java.util.*;
@Entity @Table(name="incident_evidence") @Getter @Setter @NoArgsConstructor
public class IncidentEvidence extends BaseEntity { @Column(nullable=false) private UUID profileId;@Column(nullable=false) private UUID incidentId;@Column(nullable=false) private UUID documentId; }
