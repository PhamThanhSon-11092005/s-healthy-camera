package com.app_theo_doi_suc_khoe.reminder;
import org.springframework.data.jpa.repository.*;import java.util.*;import java.time.*;
public interface MedicalAppointmentRepository extends JpaRepository<MedicalAppointment,UUID>,JpaSpecificationExecutor<MedicalAppointment>{Optional<MedicalAppointment> findByIdAndProfileId(UUID id,UUID profileId);
@Query("select a.id from MedicalAppointment a where a.status='SCHEDULED' and a.reminderSentAt is null and a.reminderAt<=:now order by a.reminderAt") List<UUID> due(Instant now,org.springframework.data.domain.Pageable page);@Query("select r.profileId from MedicalAppointment r where r.id=:id") Optional<UUID> profileId(UUID id);
}
