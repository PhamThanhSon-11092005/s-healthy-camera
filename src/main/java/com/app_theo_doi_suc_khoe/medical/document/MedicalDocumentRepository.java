package com.app_theo_doi_suc_khoe.medical.document;
import org.springframework.data.jpa.repository.*; import org.springframework.data.domain.*; import java.util.*;
public interface MedicalDocumentRepository extends JpaRepository<MedicalDocument,UUID> {
 Optional<MedicalDocument> findByIdAndProfileId(UUID id,UUID profileId);
 Page<MedicalDocument> findByProfileId(UUID profileId,Pageable page);
 List<MedicalDocument> findByProfileId(UUID profileId);
 boolean existsByProfileIdAndSha256(UUID profileId,String sha256);
 boolean existsByStorageKey(String storageKey);
 @Modifying @Query("update MedicalDocument d set d.historyId=null where d.historyId=:historyId")
 void unlinkHistory(UUID historyId);
}
