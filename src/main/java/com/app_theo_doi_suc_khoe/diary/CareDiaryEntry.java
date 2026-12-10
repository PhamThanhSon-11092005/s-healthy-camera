package com.app_theo_doi_suc_khoe.diary;

import com.app_theo_doi_suc_khoe.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "care_diary_entries")
@Getter @Setter @NoArgsConstructor
public class CareDiaryEntry extends BaseEntity {
    public enum Category { MEAL, SLEEP, ACTIVITY, CONDITION, OTHER }

    @Column(nullable = false, updatable = false)
    private UUID profileId;
    @Column(nullable = false, updatable = false)
    private UUID recordedBy;
    @Column(nullable = false)
    private UUID updatedBy;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20)
    private Category category;
    @Column(nullable = false)
    private Instant occurredAt;
    @Column(nullable = false, length = 2000)
    private String content;
}
