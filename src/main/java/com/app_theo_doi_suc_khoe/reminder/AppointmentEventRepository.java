package com.app_theo_doi_suc_khoe.reminder;
import org.springframework.data.jpa.repository.*;import java.util.*;import java.time.*;
public interface AppointmentEventRepository extends JpaRepository<AppointmentEvent,UUID>{org.springframework.data.domain.Page<AppointmentEvent> findByAppointmentId(UUID appointmentId,org.springframework.data.domain.Pageable page);}
