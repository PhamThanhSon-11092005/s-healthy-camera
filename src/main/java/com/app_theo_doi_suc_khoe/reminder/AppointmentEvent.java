package com.app_theo_doi_suc_khoe.reminder;
import com.app_theo_doi_suc_khoe.common.BaseEntity;import jakarta.persistence.*;import lombok.*;import java.time.*;import java.util.*;
@Entity @Table(name="appointment_events") @Getter @Setter @NoArgsConstructor
public class AppointmentEvent extends BaseEntity {
  private UUID appointmentId;
  private UUID actorId;
 @Column(length=30) private String action;
 @Column(length=2000) private String notes;
}
