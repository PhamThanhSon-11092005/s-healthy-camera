package com.app_theo_doi_suc_khoe.incident;
import com.app_theo_doi_suc_khoe.common.BaseEntity;import jakarta.persistence.*;import lombok.*;import java.time.*;import java.util.*;
@Entity @Table(name="care_incidents") @Getter @Setter @NoArgsConstructor
public class CareIncident extends BaseEntity {
 public enum Type{FALL,IMMOBILITY,HEALTH,OTHER} public enum Source{MANUAL,SYSTEM} public enum Status{OPEN,ACKNOWLEDGED,IN_PROGRESS,RESOLVED,CLOSED}
 @Column(nullable=false) private UUID profileId;
 @Column(nullable=false,length=160) private String title;
 @Enumerated(EnumType.STRING) @Column(nullable=false,length=30) private Type type;
 @Column(nullable=false,length=4000) private String description;
 @Column(nullable=false) private Instant occurredAt;
 @Column(length=300) private String location;
 @Enumerated(EnumType.STRING) @Column(nullable=false,length=20) private Source source;
 @Enumerated(EnumType.STRING) @Column(nullable=false,length=20) private Status status;
 private UUID recordedBy;private UUID acknowledgedBy;private Instant acknowledgedAt;
 @Column(length=4000) private String result;
 @Column(length=2000) private String notes;
 @Column(nullable=false) private boolean important;
 private UUID sosId;private UUID requestId;
}
