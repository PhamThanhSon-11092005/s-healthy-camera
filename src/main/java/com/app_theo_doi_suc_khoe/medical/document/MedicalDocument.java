package com.app_theo_doi_suc_khoe.medical.document;
import com.app_theo_doi_suc_khoe.common.BaseEntity;
import jakarta.persistence.*; import lombok.*; import java.util.UUID;
@Entity @Table(name="medical_documents") @Getter @Setter @NoArgsConstructor
public class MedicalDocument extends BaseEntity {
 @Column(nullable=false) private UUID profileId;
 private UUID historyId;
 @Column(nullable=false,length=255) private String originalName;
 @Column(nullable=false,length=80) private String contentType;
 @Column(nullable=false,length=40) private String storageKey;
 @Column(nullable=false,length=64) private String sha256;
 @Column(nullable=false) private long sizeBytes;
 @Column(nullable=false) private UUID recordedBy;
}
