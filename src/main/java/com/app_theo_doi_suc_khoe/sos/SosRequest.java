package com.app_theo_doi_suc_khoe.sos;

import com.app_theo_doi_suc_khoe.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "sos_requests")
@Getter @Setter @NoArgsConstructor
public class SosRequest extends BaseEntity {
    public enum Status { OPEN, ACKNOWLEDGED }
    @Column(nullable = false, updatable = false) private UUID profileId;
    @Column(nullable = false, updatable = false) private UUID requestedBy;
    @Column(updatable = false) private UUID submissionId;
    @Column(nullable = false, length = 1000) private String message;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private Status status;
    private UUID acknowledgedBy;
    private Instant acknowledgedAt;
}
