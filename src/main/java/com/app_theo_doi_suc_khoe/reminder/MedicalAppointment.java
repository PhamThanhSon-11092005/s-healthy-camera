package com.app_theo_doi_suc_khoe.reminder;
import com.app_theo_doi_suc_khoe.common.BaseEntity;import jakarta.persistence.*;import lombok.*;import java.time.*;import java.util.*;
@Entity @Table(name="medical_appointments") @Getter @Setter @NoArgsConstructor
public class MedicalAppointment extends BaseEntity {
  private UUID profileId;
  private UUID recordedBy;
  private Instant appointmentAt;
 @Column(length=80) private String zoneId;
 @Column(length=200) private String facility;
 @Column(length=160) private String specialty;
 @Column(length=160) private String doctor;
 @Column(length=2000) private String purpose;
 @Column(length=2000) private String notes;
  private int remindBeforeMinutes;
  private Instant reminderAt;
  private Instant reminderSentAt;
 @Column(length=20) private String status;
}
