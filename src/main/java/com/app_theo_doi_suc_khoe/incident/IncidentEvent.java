package com.app_theo_doi_suc_khoe.incident;
import com.app_theo_doi_suc_khoe.common.BaseEntity;import jakarta.persistence.*;import lombok.*;import java.util.*;
@Entity @Table(name="incident_events") @Getter @Setter @NoArgsConstructor
public class IncidentEvent extends BaseEntity {
 @Column(nullable=false) private UUID incidentId;private UUID actorId;
 @Column(length=20) private String fromStatus;
 @Column(nullable=false,length=20) private String toStatus;
 @Column(length=4000) private String notes;
}
