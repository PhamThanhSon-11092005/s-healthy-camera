package com.app_theo_doi_suc_khoe.medical;
import com.app_theo_doi_suc_khoe.common.BaseEntity;
import jakarta.persistence.*; import lombok.*; import java.time.*; import java.util.*;
@Entity @Table(name="chronic_conditions") @Getter @Setter @NoArgsConstructor
public class ChronicCondition extends BaseEntity {
 @Column(nullable=false,updatable=false) private UUID profileId;
 @Column(nullable=false,updatable=false) private UUID recordedBy;
 @Column(nullable=false) private UUID updatedBy;
 @Column(length=160) private String name;
 @Column private LocalDate diagnosedOn;
 @Column private boolean monitoring;
 @Column(length=2000) private String notes;
}
