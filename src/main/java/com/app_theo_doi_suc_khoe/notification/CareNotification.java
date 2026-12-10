package com.app_theo_doi_suc_khoe.notification;

import com.app_theo_doi_suc_khoe.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "care_notifications")
@Getter @Setter @NoArgsConstructor
public class CareNotification extends BaseEntity {
    public enum Kind { SOS_REQUESTED, SOS_ACKNOWLEDGED, SHIFT_ASSIGNED, HANDOVER_SUBMITTED, HANDOVER_ACCEPTED, INCIDENT_OPENED, INCIDENT_STATUS_CHANGED, MEDICATION_DUE, APPOINTMENT_DUE, CAMERA_AI_ALERT }
    @Column(updatable = false) private UUID profileId;
    @Column(nullable = false, updatable = false) private UUID recipientId;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 30) private Kind kind;
    @Column(nullable = false, updatable = false) private UUID resourceId;
    private Instant readAt;
}
