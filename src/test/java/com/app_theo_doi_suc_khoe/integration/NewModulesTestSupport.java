package com.app_theo_doi_suc_khoe.integration;
import org.junit.jupiter.api.BeforeEach; import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest; import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.*; import org.springframework.test.web.servlet.*; import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.http.MediaType; import org.springframework.jdbc.core.JdbcTemplate; import tools.jackson.databind.*;
import java.nio.file.*; import java.util.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*; import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
@SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("test")
abstract class NewModulesTestSupport {
 @Autowired protected MockMvc mvc; @Autowired protected ObjectMapper json; @Autowired protected JdbcTemplate jdbc;
 protected static final Path STORAGE;
 static {try{STORAGE=Files.createTempDirectory("shealthy-module-test-");}catch(Exception e){throw new ExceptionInInitializerError(e);}}
 @DynamicPropertySource static void storage(DynamicPropertyRegistry r){r.add("app.medical.storage-directory",()->STORAGE.toString());}
 protected record Account(String token,UUID id){}
 @BeforeEach void resetModules(){
  for(String t:List.of("file_deletion_tasks","care_notifications","care_handovers","care_shifts","sos_requests","profile_caregivers","care_diary_entries","cameras","emergency_contacts","monitoring_addresses","care_profiles","auth_sessions","users"))jdbc.update("DELETE FROM "+t);
 }
 protected Account account(String email)throws Exception{call(post("/api/v1/auth/register"),null,Map.of("fullName","Test","email",email,"password","Password123!"),201);var a=call(post("/api/v1/auth/login"),null,Map.of("email",email,"password","Password123!"),200);return new Account(a.path("accessToken").asText(),UUID.fromString(a.path("user").path("id").asText()));}
 protected String profile(Account a)throws Exception{return call(post("/api/v1/profiles"),a,Map.of("fullName","Test Elder","dateOfBirth","1955-01-01","ageGroup","ELDERLY","gender","UNSPECIFIED"),201).path("id").asText();}
 protected void share(Account a,String p,String email)throws Exception{call(post("/api/v1/profiles/"+p+"/caregivers"),a,Map.of("email",email),201);}
 protected JsonNode call(MockHttpServletRequestBuilder r,Account a,Object b,int status)throws Exception{
  if(a!=null)r.header("Authorization","Bearer "+a.token());if(b!=null)r.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(b));
  String s=mvc.perform(r).andExpect(status().is(status)).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);return s.isEmpty()?json.nullNode():json.readTree(s);
 }
}
