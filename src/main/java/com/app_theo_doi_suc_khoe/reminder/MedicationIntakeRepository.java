package com.app_theo_doi_suc_khoe.reminder;
import org.springframework.data.jpa.repository.*;import java.util.*;import java.time.*;
public interface MedicationIntakeRepository extends JpaRepository<MedicationIntake,UUID>,JpaSpecificationExecutor<MedicationIntake>{Optional<MedicationIntake> findByIdAndProfileId(UUID id,UUID profileId);
Optional<MedicationIntake> findByReminderIdAndScheduledAt(UUID reminderId,Instant scheduledAt);}
