package com.app_theo_doi_suc_khoe.sharing;

import com.app_theo_doi_suc_khoe.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;
import java.util.UUID;

@Entity
@Table(name = "profile_caregivers")
@Getter @Setter @NoArgsConstructor
public class ProfileCaregiver extends BaseEntity {
    @Column(nullable = false, updatable = false) private UUID profileId;
    @Column(nullable = false, updatable = false) private UUID userId;
}
