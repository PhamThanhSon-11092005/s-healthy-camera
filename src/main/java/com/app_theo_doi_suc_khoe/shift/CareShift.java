package com.app_theo_doi_suc_khoe.shift;

import com.app_theo_doi_suc_khoe.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "care_shifts")
@Getter @Setter @NoArgsConstructor
public class CareShift extends BaseEntity {
    @Column(nullable = false, updatable = false) private UUID profileId;
    @Column(nullable = false) private UUID assigneeId;
    @Column(nullable = false) private Instant startsAt;
    @Column(nullable = false) private Instant endsAt;
    @Column(length = 2000) private String notes;
}
