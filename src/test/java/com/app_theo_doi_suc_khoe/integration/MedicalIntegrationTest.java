package com.app_theo_doi_suc_khoe.integration;
import org.junit.jupiter.api.Test; import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile; import java.util.*; import java.nio.file.*;
import com.app_theo_doi_suc_khoe.medical.document.*;
import static org.assertj.core.api.Assertions.*; import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
class MedicalIntegrationTest extends NewModulesTestSupport {
 @Autowired MedicalFileCleanup cleanup;
 @Autowired MedicalDocumentService documentService;
 @Autowired org.springframework.transaction.PlatformTransactionManager transactions;
 @Test void databaseRollbackCompensatesFileWrite()throws Exception{
  var a=account("owner@medical.test");String p=profile(a);String[] key={null};
  new org.springframework.transaction.support.TransactionTemplate(transactions).execute(status->{
   var uploaded=documentService.upload(a.id(),UUID.fromString(p),null,new MockMultipartFile("file","rollback.pdf","application/pdf","%PDF-1.7 rollback fixture".getBytes()));
   key[0]=uploaded.id().toString();assertThat(Files.exists(STORAGE.resolve(key[0]))).isTrue();status.setRollbackOnly();return null;
  });
  assertThat(Files.exists(STORAGE.resolve(key[0]))).isFalse();assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM medical_documents",Integer.class)).isZero();
 }
 @Test void storageFailureDoesNotCreateMetadata()throws Exception{
  Path blocked=Files.createTempFile("shealthy-blocked-storage-",".tmp");
  var storage=new MedicalFileStorage(blocked.toString());
  assertThatThrownBy(()->storage.put(UUID.randomUUID().toString(),"fixture".getBytes())).isInstanceOf(com.app_theo_doi_suc_khoe.common.ApiException.class);
  assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM medical_documents",Integer.class)).isZero();
 }
 @Test void structuredRecordsCrudPermissionsAndValidation()throws Exception{
  var owner=account("owner@medical.test");var relative=account("relative@medical.test");var other=account("other@medical.test");String p=profile(owner);share(owner,p,"relative@medical.test");String base="/api/v1/profiles/"+p+"/medical";
  Map<String,Map<String,Object>> bodies=Map.of("chronic-conditions",Map.of("name","Reported condition","monitoring",true),"histories",Map.of("name","Past issue","occurredOn","2020-01-01","treatment","Recorded treatment"),"allergies",Map.of("allergen","Reported agent","allergyType","FOOD","reportedSeverity","USER_REPORTED"));
  for(var entry:bodies.entrySet()){
   String url=base+"/"+entry.getKey();String id=call(post(url),owner,entry.getValue(),201).path("id").asText();
   call(get(url+"/"+id),relative,null,200);call(get(url),other,null,404);call(get(url),null,null,401);
   call(post(url),relative,entry.getValue(),404);call(put(url+"/"+id),relative,entry.getValue(),404);call(delete(url+"/"+id),relative,null,404);
   call(put(url+"/"+id),owner,entry.getValue(),200);call(post(url),owner,Map.of(),400);
   call(get(url+"/"+UUID.randomUUID()),owner,null,404);call(delete(url+"/"+id),owner,null,204);call(get(url+"/"+id),owner,null,404);
  }
  call(post(base+"/histories"),owner,Map.of("name","Future","occurredOn","2999-01-01"),400);
 }
 @Test void documentsArePrivateValidateContentDeduplicateAndDeleteDurably()throws Exception{
  var owner=account("owner@medical.test");var relative=account("relative@medical.test");var other=account("other@medical.test");String p=profile(owner);share(owner,p,"relative@medical.test");String base="/api/v1/profiles/"+p+"/medical/documents";
  byte[] data="%PDF-1.7\nTest fixture".getBytes();var f=new MockMultipartFile("file","../../report.pdf","application/pdf",data);
  var result=mvc.perform(multipart(base).file(f).header("Authorization","Bearer "+owner.token())).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isCreated()).andReturn();
  var body=json.readTree(result.getResponse().getContentAsString());String id=body.path("id").asText();assertThat(body.has("storageKey")).isFalse();assertThat(body.path("originalName").asText()).isEqualTo("report.pdf");
  call(get(base+"/"+id),relative,null,200);call(get(base+"/"+id+"/download"),other,null,404);
  mvc.perform(get(base+"/"+id+"/download").header("Authorization","Bearer "+relative.token())).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().bytes(data));
  mvc.perform(multipart(base).file(f).header("Authorization","Bearer "+owner.token())).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isConflict());
  mvc.perform(multipart(base).file(f).header("Authorization","Bearer "+relative.token())).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isNotFound());
  mvc.perform(multipart(base).file(new MockMultipartFile("file","bad.png","image/png","not a png".getBytes())).header("Authorization","Bearer "+owner.token())).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest());
  call(delete(base+"/"+id),relative,null,404);call(delete(base+"/"+id),owner,null,204);call(get(base+"/"+id+"/download"),owner,null,404);
  cleanup.cleanup();assertThat(Files.exists(STORAGE.resolve(id))).isFalse();
 }
 @Test void profileDeletionQueuesFilesAndHistoryReferencesStayInProfile()throws Exception{
  var owner=account("owner@medical.test");String p=profile(owner),p2=profile(owner);String h=call(post("/api/v1/profiles/"+p+"/medical/histories"),owner,Map.of("name","Past"),201).path("id").asText();
  var f=new MockMultipartFile("file","report.pdf","application/pdf","%PDF-1.7 test".getBytes());String b="/api/v1/profiles/"+p+"/medical/documents";
  mvc.perform(multipart("/api/v1/profiles/"+p2+"/medical/documents").file(f).param("historyId",h).header("Authorization","Bearer "+owner.token())).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isNotFound());
  var r=mvc.perform(multipart(b).file(f).param("historyId",h).header("Authorization","Bearer "+owner.token())).andReturn();String id=json.readTree(r.getResponse().getContentAsString()).path("id").asText();
  call(delete("/api/v1/profiles/"+p+"/medical/histories/"+h),owner,null,204);assertThat(call(get(b+"/"+id),owner,null,200).path("historyId").isNull()).isTrue();
  call(delete("/api/v1/profiles/"+p),owner,null,204);cleanup.cleanup();assertThat(Files.exists(STORAGE.resolve(id))).isFalse();
 }
}
