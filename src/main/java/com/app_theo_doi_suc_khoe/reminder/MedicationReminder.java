package com.app_theo_doi_suc_khoe.reminder;
import com.app_theo_doi_suc_khoe.common.BaseEntity;import jakarta.persistence.*;import lombok.*;import java.time.*;import java.util.*;
@Entity @Table(name="medication_reminders") @Getter @Setter @NoArgsConstructor
public class MedicationReminder extends BaseEntity {
  private UUID profileId;
  private UUID recordedBy;
 @Column(length=160) private String medicineName;
 @Column(length=300) private String dosage;
 @Column(length=2000) private String instructions;
  private LocalDate startsOn;
  private LocalDate endsOn;
 @Column(length=80) private String zoneId;
 @Column(length=20) private String frequency;
  private int weekdays;
  private boolean enabled;
  private boolean deleted;
}
