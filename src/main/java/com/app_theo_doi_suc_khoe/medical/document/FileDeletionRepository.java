package com.app_theo_doi_suc_khoe.medical.document;
import org.springframework.data.jpa.repository.JpaRepository; import java.util.*;
public interface FileDeletionRepository extends JpaRepository<FileDeletionTask,UUID> {
 List<FileDeletionTask> findTop100ByOrderByCreatedAtAsc();
}
