package com.app_theo_doi_suc_khoe.medical.document;
import lombok.RequiredArgsConstructor; import org.springframework.stereotype.Service;
import org.springframework.scheduling.annotation.Scheduled; import org.springframework.transaction.annotation.Transactional;
import java.time.*;
@Service @RequiredArgsConstructor
public class MedicalFileCleanup {
 private final FileDeletionRepository tasks; private final MedicalDocumentRepository documents; private final MedicalFileStorage files; private final Clock clock;
 @Scheduled(fixedDelayString="${app.medical.cleanup-delay:PT1M}", initialDelayString="${app.medical.cleanup-delay:PT1M}") @Transactional
 public void cleanup(){
  for(var task:tasks.findTop100ByOrderByCreatedAtAsc())if(!documents.existsByStorageKey(task.getStorageKey())&&files.remove(task.getStorageKey()))tasks.delete(task);
  // Recover orphan objects left by a process crash between disk write and DB commit.
  for(String key:files.stale(clock.instant().minus(Duration.ofDays(1))))if(!documents.existsByStorageKey(key))files.remove(key);
 }
}
