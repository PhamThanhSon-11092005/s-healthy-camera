package com.app_theo_doi_suc_khoe.integration;
import org.junit.jupiter.api.Test;import java.util.*;import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
class MeasurementIntegrationTest extends NewModulesTestSupport {
 Map<String,Object> heart(String at){return Map.of("type","HEART_RATE","value",72,"unit","bpm","measuredAt",at);}
 @Test void crudPermissionsFilteringAndChart()throws Exception{
  var owner=account("owner@measurement.test");var author=account("author@measurement.test");var helper=account("helper@measurement.test");var other=account("other@measurement.test");String p=profile(owner);share(owner,p,"author@measurement.test");share(owner,p,"helper@measurement.test");String b="/api/v1/profiles/"+p+"/health-measurements";
  String id=call(post(b),author,heart("2026-01-01T01:00:00Z"),201).path("id").asText();call(get(b+"/"+id),helper,null,200);
  call(put(b+"/"+id),helper,heart("2026-01-01T01:00:00Z"),403);call(delete(b+"/"+id),helper,null,403);
  call(put(b+"/"+id),author,heart("2026-01-01T02:00:00Z"),200);call(get(b),other,null,404);call(get(b),null,null,401);
  call(post(b),owner,Map.of("type","BLOOD_PRESSURE","value",120,"secondaryValue",80,"unit","mmHg","measuredAt","2026-01-01T03:00:00Z"),201);
  assertThat(call(get(b+"?type=HEART_RATE&size=1"),owner,null,200).path("totalElements").asInt()).isEqualTo(1);
  assertThat(call(get(b+"?from=2026-01-02T00:00:00Z"),author,null,200).path("items").isEmpty()).isTrue();
  var chart=call(get(b+"/chart?type=BLOOD_PRESSURE&from=2026-01-01&to=2026-01-31&bucket=MONTH"),helper,null,200);
  assertThat(chart.path("points").get(0).path("secondaryAverage").decimalValue()).isEqualByComparingTo("80");
  call(delete("/api/v1/profiles/"+p+"/caregivers/"+author.id()),owner,null,204);call(delete(b+"/"+id),author,null,404);
  call(delete(b+"/"+id),owner,null,204);call(get(b+"/"+id),owner,null,404);
 }
 @Test void rejectsInvalidAndDuplicateMeasurements()throws Exception{
  var a=account("owner@measurement.test");String b="/api/v1/profiles/"+profile(a)+"/health-measurements";
  call(post(b),a,heart("2026-01-01T01:00:00Z"),201);call(post(b),a,heart("2026-01-01T01:00:00Z"),409);
  for(var patch:List.of(Map.of("value",-1),Map.of("unit","wrong"),Map.of("measuredAt","2999-01-01T00:00:00Z"),Map.of("secondaryValue",1),Map.of("value",1.234))){var body=new HashMap<>(heart("2026-01-02T00:00:00Z"));body.putAll(patch);call(post(b),a,body,400);}
  call(post(b),a,Map.of(),400);call(get(b+"/"+UUID.randomUUID()),a,null,404);call(get(b+"?size=101"),a,null,400);
  call(get(b+"/chart?type=HEART_RATE&from=2026-01-01&to=2026-01-31&zoneId=bad"),a,null,400);
 }
 @Test void concurrentSameMeasurementCreatesOnlyOneRow()throws Exception{
  var a=account("owner@measurement.test");String b="/api/v1/profiles/"+profile(a)+"/health-measurements";String body=json.writeValueAsString(heart("2026-01-01T01:00:00Z"));var start=new CountDownLatch(1);
  try(var pool=Executors.newFixedThreadPool(2)){Callable<Integer> task=()->{start.await();return mvc.perform(post(b).header("Authorization","Bearer "+a.token()).contentType("application/json").content(body)).andReturn().getResponse().getStatus();};var one=pool.submit(task);var two=pool.submit(task);start.countDown();assertThat(List.of(one.get(15,TimeUnit.SECONDS),two.get(15,TimeUnit.SECONDS))).containsExactlyInAnyOrder(201,409);}
 }
}
