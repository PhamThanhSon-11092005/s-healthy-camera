package com.app_theo_doi_suc_khoe.integration;
import org.junit.jupiter.api.Test;import java.util.*;import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
class IncidentIntegrationTest extends NewModulesTestSupport {
 @Test void evidenceUsesPrivateDocumentsFromSameProfile()throws Exception{
  var a=account("owner@incident.test");String p=profile(a),other=profile(a);String b="/api/v1/profiles/"+p+"/incidents";
  String id=call(post(b),a,body(),201).path("id").asText();var file=new org.springframework.mock.web.MockMultipartFile("file","evidence.pdf","application/pdf","%PDF-1.7 evidence fixture".getBytes());
  var response=mvc.perform(multipart("/api/v1/profiles/"+p+"/medical/documents").file(file).header("Authorization","Bearer "+a.token())).andReturn();
  String document=json.readTree(response.getResponse().getContentAsString()).path("id").asText();
  call(post(b+"/"+id+"/evidence"),a,Map.of("documentId",document),201);call(post(b+"/"+id+"/evidence"),a,Map.of("documentId",document),409);
  String wrong=call(post("/api/v1/profiles/"+other+"/incidents"),a,body(),201).path("id").asText();call(post("/api/v1/profiles/"+other+"/incidents/"+wrong+"/evidence"),a,Map.of("documentId",document),404);
  assertThat(call(get(b+"/"+id+"/evidence"),a,null,200).size()).isEqualTo(1);call(delete(b+"/"+id+"/evidence/"+document),a,null,204);
 }
 Map<String,Object> body(){return Map.of("title","Reported fall","type","FALL","description","Family report only","occurredAt","2026-01-01T01:00:00Z","important",true,"requestId",UUID.randomUUID());}
 @Test void incidentWorkflowHistoryAndSosRemainDistinct()throws Exception{
  var owner=account("owner@incident.test");var relative=account("relative@incident.test");var other=account("other@incident.test");String p=profile(owner);share(owner,p,"relative@incident.test");String b="/api/v1/profiles/"+p+"/incidents";
  String sos=call(post("/api/v1/profiles/"+p+"/sos-requests"),owner,Map.of("message","Manual SOS"),201).path("id").asText();var data=new HashMap<>(body());data.put("sosId",sos);
  String id=call(post(b),relative,data,201).path("id").asText();call(post(b),relative,data,409);String detail=b+"/"+id;
  call(get(detail),other,null,404);call(get(b),null,null,401);call(get(detail),owner,null,200);
  call(put(detail),relative,data,200);call(put(detail+"/status"),owner,Map.of("status","RESOLVED","result","Done"),409);
  call(post(detail+"/acknowledge"),relative,null,200);call(post(detail+"/acknowledge"),owner,null,200);
  call(put(detail+"/status"),relative,Map.of("status","IN_PROGRESS"),200);call(put(detail+"/status"),relative,Map.of("status","RESOLVED"),400);
  call(put(detail+"/status"),relative,Map.of("status","RESOLVED","result","Family checked"),200);call(put(detail+"/status"),owner,Map.of("status","CLOSED"),200);
  assertThat(call(get(detail+"/history"),owner,null,200).path("totalElements").asInt()).isEqualTo(6);
  assertThat(call(get("/api/v1/profiles/"+p+"/sos-requests/"+sos),owner,null,200).path("status").asText()).isEqualTo("OPEN");
  assertThat(call(get(b+"?status=CLOSED&size=1"),relative,null,200).path("totalElements").asInt()).isEqualTo(1);
  call(delete(detail),owner,null,409);
 }
 @Test void validatesSourceProfileLinksAndOpenDeletion()throws Exception{
  var a=account("owner@incident.test");String p=profile(a),p2=profile(a),b="/api/v1/profiles/"+p+"/incidents";
  call(post(b),a,Map.of(),400);var data=new HashMap<>(body());data.put("source","SYSTEM");call(post(b),a,data,403);
  String sos=call(post("/api/v1/profiles/"+p2+"/sos-requests"),a,Map.of("message","Other profile"),201).path("id").asText();data=new HashMap<>(body());data.put("sosId",sos);call(post(b),a,data,404);
  String id=call(post(b),a,body(),201).path("id").asText();call(delete(b+"/"+id),a,null,204);call(get(b+"/"+id),a,null,404);call(get(b+"/"+UUID.randomUUID()),a,null,404);
 }
 @Test void dailySummaryUsesLocalDateBoundariesAndDoesNotInventData()throws Exception{
  var a=account("owner@incident.test");String p=profile(a),b="/api/v1/profiles/"+p+"/diary-entries";
  call(post(b),a,Map.of("category","SLEEP","occurredAt","2026-01-01T17:00:00Z","content","Recorded sleep"),201);
  var first=call(get(b+"/daily-summary?date=2026-01-01"),a,null,200);assertThat(first.path("hasData").asBoolean()).isFalse();assertThat(first.path("totalEntries").asInt()).isZero();
  var second=call(get(b+"/daily-summary?date=2026-01-02"),a,null,200);assertThat(second.path("totalEntries").asInt()).isEqualTo(1);assertThat(second.path("entries").path("MEAL").isEmpty()).isTrue();
  call(get(b+"/daily-summary?date=2026-01-02&zoneId=bad"),a,null,400);
 }
 @Test void simultaneousAcknowledgementsAreIdempotent()throws Exception{
  var a=account("owner@incident.test");String p=profile(a),b="/api/v1/profiles/"+p+"/incidents";String id=call(post(b),a,body(),201).path("id").asText();
  var start=new CountDownLatch(1);try(var pool=Executors.newFixedThreadPool(2)){Callable<Integer> task=()->{start.await();return mvc.perform(post(b+"/"+id+"/acknowledge").header("Authorization","Bearer "+a.token())).andReturn().getResponse().getStatus();};var one=pool.submit(task);var two=pool.submit(task);start.countDown();assertThat(one.get(15,TimeUnit.SECONDS)).isEqualTo(200);assertThat(two.get(15,TimeUnit.SECONDS)).isEqualTo(200);}
  assertThat(call(get(b+"/"+id+"/history"),a,null,200).path("totalElements").asInt()).isEqualTo(2);
  assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM care_notifications WHERE kind='INCIDENT_STATUS_CHANGED'",Integer.class)).isEqualTo(1);
 }
}
