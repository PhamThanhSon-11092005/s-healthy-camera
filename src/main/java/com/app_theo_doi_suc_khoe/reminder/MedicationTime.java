package com.app_theo_doi_suc_khoe.reminder;
import com.app_theo_doi_suc_khoe.common.BaseEntity;import jakarta.persistence.*;import lombok.*;import java.time.*;import java.util.*;
@Entity @Table(name="medication_reminder_times") @Getter @Setter @NoArgsConstructor
public class MedicationTime extends BaseEntity {
  private UUID reminderId;
  private LocalTime localTime;
  private Instant nextDueAt;
}
