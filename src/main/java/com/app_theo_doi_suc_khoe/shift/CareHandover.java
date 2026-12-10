package com.app_theo_doi_suc_khoe.shift;

import com.app_theo_doi_suc_khoe.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "care_handovers")
@Getter @Setter @NoArgsConstructor
public class CareHandover extends BaseEntity {
    @Column(nullable = false, updatable = false) private UUID profileId;
    @Column(nullable = false, updatable = false) private UUID sourceShiftId;
    @Column(nullable = false, updatable = false) private UUID targetShiftId;
    @Column(nullable = false, updatable = false) private UUID submittedBy;
    @Column(nullable = false, length = 2000) private String completedNotes;
    @Column(length = 2000) private String pendingNotes;
    private UUID acceptedBy;
    private Instant acceptedAt;
}
