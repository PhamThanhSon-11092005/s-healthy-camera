package com.app_theo_doi_suc_khoe.reminder;
import lombok.RequiredArgsConstructor;import org.springframework.stereotype.Component;import org.springframework.scheduling.annotation.Scheduled;import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;import org.springframework.data.domain.PageRequest;import java.time.Clock;
@Component @RequiredArgsConstructor @lombok.extern.slf4j.Slf4j @ConditionalOnProperty(name="app.reminders.scheduler-enabled",havingValue="true",matchIfMissing=true)
public class ReminderScheduler {
 private final MedicationTimeRepository times;private final MedicalAppointmentRepository appointments;private final MedicationService medication;private final AppointmentService appointment;private final Clock clock;
 @Scheduled(fixedDelayString="${app.reminders.check-delay:PT30S}",initialDelayString="${app.reminders.check-delay:PT30S}")
 public void checkDue(){
  for(var id:times.due(clock.instant(),PageRequest.of(0,100)))try{medication.process(id);}catch(RuntimeException e){log.warn("Một lịch thuốc chưa xử lý được; sẽ thử lại ở lượt sau.");}
  for(var id:appointments.due(clock.instant(),PageRequest.of(0,100)))try{appointment.process(id);}catch(RuntimeException e){log.warn("Một lịch tái khám chưa xử lý được; sẽ thử lại ở lượt sau.");}
 }
}
