package com.app_theo_doi_suc_khoe.profile;

import com.app_theo_doi_suc_khoe.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;
import java.util.UUID;

@Entity
@Table(name = "emergency_contacts")
@Getter @Setter @NoArgsConstructor
public class EmergencyContact extends BaseEntity {
    @Column(nullable = false)
    private UUID profileId;
    @Column(nullable = false, length = 120)
    private String fullName;
    @Column(nullable = false, length = 30)
    private String phone;
    @Column(nullable = false, length = 80)
    private String relationship;
    @Column(nullable = false)
    private int priority;
    @Column(nullable = false)
    private boolean voiceConsent;
    @Column(nullable = false)
    private boolean cameraFallback;
}
