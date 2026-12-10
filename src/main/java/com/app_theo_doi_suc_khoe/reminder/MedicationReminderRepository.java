package com.app_theo_doi_suc_khoe.reminder;
import org.springframework.data.jpa.repository.*;import java.util.*;import java.time.*;
public interface MedicationReminderRepository extends JpaRepository<MedicationReminder,UUID>{Optional<MedicationReminder> findByIdAndProfileId(UUID id,UUID profileId);
List<MedicationReminder> findByProfileIdAndDeletedFalseOrderByCreatedAtDesc(UUID profileId);
@Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE) @Query("select r from MedicationReminder r where r.id=:id") Optional<MedicationReminder> lockById(UUID id);@Query("select r.profileId from MedicationReminder r where r.id=:id") Optional<UUID> profileId(UUID id);
}
