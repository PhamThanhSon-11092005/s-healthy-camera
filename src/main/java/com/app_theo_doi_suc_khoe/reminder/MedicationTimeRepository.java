package com.app_theo_doi_suc_khoe.reminder;
import org.springframework.data.jpa.repository.*;import java.util.*;import java.time.*;
public interface MedicationTimeRepository extends JpaRepository<MedicationTime,UUID>{List<MedicationTime> findByReminderIdOrderByLocalTimeAsc(UUID reminderId);
void deleteByReminderId(UUID reminderId);
@Query("select t.reminderId from MedicationTime t,MedicationReminder r where t.reminderId=r.id and r.enabled=true and r.deleted=false and t.nextDueAt<=:now group by t.reminderId order by min(t.nextDueAt)") List<UUID> due(Instant now,org.springframework.data.domain.Pageable page);}
