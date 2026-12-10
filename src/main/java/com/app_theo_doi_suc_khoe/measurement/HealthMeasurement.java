package com.app_theo_doi_suc_khoe.measurement;
import com.app_theo_doi_suc_khoe.common.BaseEntity;import jakarta.persistence.*;import lombok.*;import java.time.*;import java.math.BigDecimal;import java.util.UUID;
@Entity @Table(name="health_measurements") @Getter @Setter @NoArgsConstructor
public class HealthMeasurement extends BaseEntity {
 public enum Type {BLOOD_PRESSURE,HEART_RATE,TEMPERATURE}
 @Column(nullable=false,updatable=false) private UUID profileId;
 @Column(nullable=false,updatable=false) private UUID recordedBy;
 @Column(nullable=false) private UUID updatedBy;
 @Enumerated(EnumType.STRING) @Column(nullable=false,length=30) private Type type;
 @Column(name="primary_value",nullable=false,precision=8,scale=2) private BigDecimal value;
 @Column(precision=8,scale=2) private BigDecimal secondaryValue;
 @Column(nullable=false,length=10) private String unit;
 @Column(nullable=false) private Instant measuredAt;
 @Column(length=2000) private String notes;
}
