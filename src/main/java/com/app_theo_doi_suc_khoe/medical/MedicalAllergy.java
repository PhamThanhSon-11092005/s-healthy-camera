package com.app_theo_doi_suc_khoe.medical;
import com.app_theo_doi_suc_khoe.common.BaseEntity;
import jakarta.persistence.*; import lombok.*; import java.time.*; import java.util.*;
@Entity @Table(name="medical_allergies") @Getter @Setter @NoArgsConstructor
public class MedicalAllergy extends BaseEntity {
 @Column(nullable=false,updatable=false) private UUID profileId;
 @Column(nullable=false,updatable=false) private UUID recordedBy;
 @Column(nullable=false) private UUID updatedBy;
 @Column(length=160) private String allergen;
 @Column(length=80) private String allergyType;
 @Column(length=2000) private String manifestations;
 @Column(length=80) private String reportedSeverity;
 @Column(length=2000) private String notes;
}
