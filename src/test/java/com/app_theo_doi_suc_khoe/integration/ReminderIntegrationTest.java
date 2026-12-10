package com.app_theo_doi_suc_khoe.integration;
import com.app_theo_doi_suc_khoe.reminder.*;import org.junit.jupiter.api.*;import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;import java.time.*;import java.util.*;import java.util.concurrent.*;
import static org.mockito.Mockito.*;import static org.assertj.core.api.Assertions.*;import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
class ReminderIntegrationTest extends NewModulesTestSupport {
 @MockitoBean Clock clock;
 @Autowired MedicationService medication;@Autowired AppointmentService appointments;@Autowired MedicationTimeRepository times;@Autowired MedicalAppointmentRepository appointmentRepository;
 @BeforeEach void time(){when(clock.instant()).thenReturn(Instant.parse("2026-11-08T01:00:00Z"));}
 void at(String value){when(clock.instant()).thenReturn(Instant.parse(value));}
 Map<String,Object> medicine(){return Map.of("medicineName","User supplied medicine","dosage","As recorded in prescription","startsOn","2026-11-08","zoneId","Asia/Ho_Chi_Minh","frequency","DAILY","times",List.of("08:30","10:00"),"enabled",true);}
 void tick(){new ReminderScheduler(times,appointmentRepository,medication,appointments,clock).checkDue();}
 @Test void dueNotificationsConfirmationTodayAndSoftDeletion()throws Exception{
  var owner=account("owner@reminder.test");var relative=account("relative@reminder.test");var other=account("other@reminder.test");String p=profile(owner);share(owner,p,"relative@reminder.test");String b="/api/v1/profiles/"+p;
  String id=call(post(b+"/medication-reminders"),owner,medicine(),201).path("id").asText();call(get(b+"/medication-reminders/"+id),relative,null,200);call(post(b+"/medication-reminders"),relative,medicine(),404);
  assertThat(call(get(b+"/medication-reminders/today"),relative,null,200).size()).isEqualTo(2);
  at("2026-11-08T01:30:00Z");tick();tick();
  var history=call(get(b+"/medication-intakes"),relative,null,200);assertThat(history.path("totalElements").asInt()).isEqualTo(1);String intake=history.path("items").get(0).path("id").asText();
  call(put(b+"/medication-intakes/"+intake+"/confirmation"),other,Map.of("status","TAKEN"),404);
  call(put(b+"/medication-intakes/"+intake+"/confirmation"),relative,Map.of("status","TAKEN"),200);call(put(b+"/medication-intakes/"+intake+"/confirmation"),owner,Map.of("status","TAKEN"),200);
  call(put(b+"/medication-intakes/"+intake+"/confirmation"),relative,Map.of("status","SKIPPED"),409);
  assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM care_notifications WHERE kind='MEDICATION_DUE'",Integer.class)).isEqualTo(2);
  call(delete(b+"/medication-reminders/"+id),owner,null,204);call(get(b+"/medication-reminders/"+id),owner,null,404);at("2026-11-08T03:00:00Z");tick();
  assertThat(call(get(b+"/medication-intakes"),owner,null,200).path("totalElements").asInt()).isEqualTo(1);
  call(get(b+"/medication-reminders"),null,null,401);call(get(b+"/medication-reminders"),other,null,404);
 }
 @Test void persistentCursorCatchesUpAndKeepsPriorConfirmation()throws Exception{
  var a=account("owner@reminder.test");String p=profile(a),b="/api/v1/profiles/"+p;var request=new HashMap<>(medicine());request.put("times",List.of("08:30"));
  String id=call(post(b+"/medication-reminders"),a,request,201).path("id").asText();at("2026-11-08T01:30:00Z");medication.process(UUID.fromString(id));String log=call(get(b+"/medication-intakes"),a,null,200).path("items").get(0).path("id").asText();
  call(put(b+"/medication-intakes/"+log+"/confirmation"),a,Map.of("status","SKIPPED"),200);
  at("2026-11-11T01:30:00Z");medication.process(UUID.fromString(id));medication.process(UUID.fromString(id));
  assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM medication_intake_logs",Integer.class)).isEqualTo(4);
  assertThat(jdbc.queryForObject("SELECT status FROM medication_intake_logs WHERE id=?",String.class,UUID.fromString(log))).isEqualTo("SKIPPED");
 }
 @Test void weeklyDstOverlapSchedulesOnlyOneLocalOccurrence()throws Exception{
  at("2026-11-01T04:00:00Z");var a=account("owner@reminder.test");String p=profile(a);var request=new HashMap<>(medicine());request.put("startsOn","2026-11-01");request.put("zoneId","America/New_York");request.put("frequency","WEEKLY");request.put("weekdays",List.of("SUNDAY"));request.put("times",List.of("01:30"));
  String id=call(post("/api/v1/profiles/"+p+"/medication-reminders"),a,request,201).path("id").asText();at("2026-11-01T06:30:00Z");medication.process(UUID.fromString(id));medication.process(UUID.fromString(id));
  assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM medication_intake_logs",Integer.class)).isEqualTo(1);
  assertThat(times.findByReminderIdOrderByLocalTimeAsc(UUID.fromString(id)).get(0).getNextDueAt()).isEqualTo(Instant.parse("2026-11-08T06:30:00Z"));
 }
 @Test void vietnamMidnightKeepsDoseIdentityAndPreviousConfirmationAfterScheduleEdit() throws Exception {
  at("2026-11-08T16:58:00Z");
  var owner = account("midnight-reminder@example.test");
  String profilePath = "/api/v1/profiles/" + profile(owner);
  var schedule = new HashMap<>(medicine());
  schedule.put("times", List.of("23:59", "00:00"));
  String reminder = call(post(profilePath + "/medication-reminders"), owner, schedule, 201).path("id").asText();

  at("2026-11-08T16:59:00Z");
  tick();
  var before = call(get(profilePath + "/medication-reminders/today"), owner, null, 200).get(1);
  assertThat(Instant.parse(before.path("scheduledAt").asText())).isEqualTo(Instant.parse("2026-11-08T16:59:00Z"));
  String confirmedId = before.path("intakeId").asText();
  call(put(profilePath + "/medication-intakes/" + confirmedId + "/confirmation"), owner, Map.of("status", "TAKEN"), 200);

  at("2026-11-08T17:00:00Z");
  tick();
  var after = call(get(profilePath + "/medication-reminders/today"), owner, null, 200).get(0);
  assertThat(Instant.parse(after.path("scheduledAt").asText())).isEqualTo(Instant.parse("2026-11-08T17:00:00Z"));
  assertThat(after.path("intakeId").asText()).isNotEqualTo(confirmedId);
  assertThat(after.path("status").asText()).isEqualTo("PENDING");
  schedule.put("times", List.of("06:30"));
  call(put(profilePath + "/medication-reminders/" + reminder), owner, schedule, 200);
  assertThat(call(get(profilePath + "/medication-intakes/" + confirmedId), owner, null, 200).path("status").asText())
          .isEqualTo("TAKEN");
 }
 @Test void rejectsBadSchedulesAndSupportsDisabledUpdates()throws Exception{
  var a=account("owner@reminder.test");String b="/api/v1/profiles/"+profile(a)+"/medication-reminders";
  var invalid=new HashMap<>(medicine());invalid.put("zoneId","invalid");call(post(b),a,invalid,400);
  invalid=new HashMap<>(medicine());invalid.put("times",List.of("08:00","08:00"));call(post(b),a,invalid,409);
  invalid=new HashMap<>(medicine());invalid.put("frequency","WEEKLY");call(post(b),a,invalid,400);call(post(b),a,Map.of(),400);
  String id=call(post(b),a,medicine(),201).path("id").asText();var disabled=new HashMap<>(medicine());disabled.put("enabled",false);call(put(b+"/"+id),a,disabled,200);at("2026-11-08T03:00:00Z");tick();assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM medication_intake_logs",Integer.class)).isZero();call(get(b+"/"+UUID.randomUUID()),a,null,404);
 }
 @Test void appointmentsNotifyOnceAndHaveLifecycleHistory()throws Exception{
  var owner=account("owner@reminder.test");var relative=account("relative@reminder.test");String p=profile(owner);share(owner,p,"relative@reminder.test");String b="/api/v1/profiles/"+p+"/appointments";
  Map<String,Object> request=Map.of("appointmentAt","2026-11-08T03:00:00Z","zoneId","Asia/Ho_Chi_Minh","facility","Test facility","purpose","User supplied follow-up","remindBeforeMinutes",60);
  String id=call(post(b),owner,request,201).path("id").asText();call(put(b+"/"+id),owner,request,200);call(put(b+"/"+id),relative,request,404);call(get(b),null,null,401);
  call(put(b+"/"+id+"/status"),owner,Map.of("status","COMPLETED"),400);at("2026-11-08T02:00:00Z");
  try(var pool=Executors.newFixedThreadPool(2)){var one=pool.submit(()->appointments.process(UUID.fromString(id)));var two=pool.submit(()->appointments.process(UUID.fromString(id)));one.get(15,TimeUnit.SECONDS);two.get(15,TimeUnit.SECONDS);}tick();
  assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM care_notifications WHERE kind='APPOINTMENT_DUE'",Integer.class)).isEqualTo(2);
  at("2026-11-08T03:00:00Z");call(put(b+"/"+id+"/status"),owner,Map.of("status","COMPLETED"),200);call(put(b+"/"+id+"/status"),owner,Map.of("status","COMPLETED"),200);
  assertThat(call(get(b+"/"+id+"/history"),relative,null,200).path("totalElements").asInt()).isEqualTo(3);
  call(delete(b+"/"+id),owner,null,409);call(get(b+"/"+UUID.randomUUID()),owner,null,404);
  var future=new HashMap<>(request);future.put("appointmentAt","2026-11-09T03:00:00Z");String cancel=call(post(b),owner,future,201).path("id").asText();call(delete(b+"/"+cancel),owner,null,204);
 }
}
