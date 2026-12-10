package com.app_theo_doi_suc_khoe.profile;

import com.app_theo_doi_suc_khoe.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "care_profiles")
@Getter @Setter @NoArgsConstructor
public class CareProfile extends BaseEntity {
    public enum AgeGroup { ELDERLY, CHILD, ADULT }
    public enum Gender { MALE, FEMALE, OTHER, UNSPECIFIED }

    @Column(nullable = false)
    private UUID ownerId;
    @Column(nullable = false, length = 120)
    private String fullName;
    @Column(nullable = false)
    private LocalDate dateOfBirth;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20)
    private AgeGroup ageGroup;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20)
    private Gender gender;
    @Column(length = 2000)
    private String medicalNotes;
}
