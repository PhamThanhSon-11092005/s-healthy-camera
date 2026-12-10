package com.app_theo_doi_suc_khoe.medical.document;
import com.app_theo_doi_suc_khoe.common.BaseEntity;
import jakarta.persistence.*; import lombok.*;
@Entity @Table(name="file_deletion_tasks") @Getter @Setter @NoArgsConstructor
public class FileDeletionTask extends BaseEntity {
 @Column(nullable=false,length=40) private String storageKey;
}
