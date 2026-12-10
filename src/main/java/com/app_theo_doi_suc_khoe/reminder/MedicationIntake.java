package com.app_theo_doi_suc_khoe.reminder;
import com.app_theo_doi_suc_khoe.common.BaseEntity;import jakarta.persistence.*;import lombok.*;import java.time.*;import java.util.*;
@Entity @Table(name="medication_intake_logs") @Getter @Setter @NoArgsConstructor
public class MedicationIntake extends BaseEntity {
 @Column(length=160) private String medicineName;
 @Column(length=300) private String dosage;
  private UUID reminderId;
  private UUID profileId;
  private Instant scheduledAt;
 @Column(length=20) private String status;
  private UUID confirmedBy;
  private Instant confirmedAt;
 @Column(length=2000) private String notes;
}
