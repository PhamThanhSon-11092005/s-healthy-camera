package com.app_theo_doi_suc_khoe.integration;

import com.app_theo_doi_suc_khoe.auth.AuthService;
import com.app_theo_doi_suc_khoe.camera.CameraSecretCipher;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class FoundationApiIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired CameraSecretCipher cipher;

    @BeforeEach
    void resetDatabase() {
        for (String table : List.of("care_notifications", "care_handovers", "care_shifts", "sos_requests", "profile_caregivers",
                "care_diary_entries", "cameras", "emergency_contacts", "monitoring_addresses", "care_profiles", "auth_sessions", "users"))
            jdbc.update("DELETE FROM " + table);
    }

    @Test
    void fullJourneyPersistsDataAfterLogoutAndLoginWithoutLeakingSecrets() throws Exception {
        String token = account("son@example.com");
        JsonNode me = result(get("/api/v1/auth/me"), token, null, 200);
        String profileId = createProfile(token);
        result(put("/api/v1/profiles/" + profileId + "/address"), token, address(), 200);
        JsonNode contact = result(post("/api/v1/profiles/" + profileId + "/emergency-contacts"), token, contact(), 201);
        result(get("/api/v1/profiles/" + profileId + "/emergency-contacts/" + contact.path("id").asText()), token, null, 200);
        JsonNode camera = result(post("/api/v1/cameras"), token, camera(profileId), 201);
        assertThat(camera.path("ownerAccountId").asText()).isEqualTo(me.path("id").asText());
        assertThat(camera.path("status").asText()).isEqualTo("NOT_CONNECTED");
        assertThat(camera.path("credentialsConfigured").asBoolean()).isTrue();
        assertThat(camera.toString()).doesNotContain("rtsp://", "camera-secret", "streamUrl", "password", "username");
        assertThat(jdbc.queryForObject("SELECT password_hash FROM users", String.class)).startsWith("$2");
        assertThat(jdbc.queryForObject("SELECT token_hash FROM auth_sessions", String.class)).isEqualTo(AuthService.hashToken(token));
        String cameraId = camera.path("id").asText();
        String encrypted = jdbc.queryForObject("SELECT password_encrypted FROM cameras", String.class);
        assertThat(encrypted).doesNotContain("camera-secret");
        assertThat(cipher.decrypt(encrypted, cameraId + ":password")).isEqualTo("camera-secret");
        String encryptedUrl = jdbc.queryForObject("SELECT stream_url_encrypted FROM cameras", String.class);
        assertThat(encryptedUrl).doesNotContain("192.168.");
        assertThat(cipher.decrypt(encryptedUrl, cameraId + ":url")).isEqualTo("rtsp://192.168.1.50:554/stream1");

        result(post("/api/v1/auth/logout"), token, null, 204);
        result(get("/api/v1/profiles"), token, null, 401);
        String nextToken = login("son@example.com");
        assertThat(nextToken).isNotEqualTo(token);
        assertThat(result(get("/api/v1/profiles"), nextToken, null, 200).size()).isEqualTo(1);
        assertThat(result(get("/api/v1/profiles/" + profileId + "/address"), nextToken, null, 200)
                .path("addressLine").asText()).isEqualTo("12 Duong A");
        assertThat(result(get("/api/v1/profiles/" + profileId + "/emergency-contacts"), nextToken, null, 200)
                .get(0).path("id").asText()).isEqualTo(contact.path("id").asText());
        assertThat(result(get("/api/v1/cameras?profileId=" + profileId), nextToken, null, 200)
                .get(0).path("id").asText()).isEqualTo(cameraId);
    }

    @Test
    void secondAccountCannotReadChangeDeleteOrAttachResourcesOwnedByFirstAccount() throws Exception {
        String owner = account("owner@example.com");
        String profileId = createProfile(owner);
        result(put("/api/v1/profiles/" + profileId + "/address"), owner, address(), 200);
        String contactId = result(post("/api/v1/profiles/" + profileId + "/emergency-contacts"), owner, contact(), 201).path("id").asText();
        String cameraId = result(post("/api/v1/cameras"), owner, camera(profileId), 201).path("id").asText();
        String stranger = account("stranger@example.com");
        String base = "/api/v1/profiles/" + profileId;
        result(get(base), stranger, null, 404);
        result(put(base), stranger, profile(), 404);
        result(delete(base), stranger, null, 404);
        result(get(base + "/address"), stranger, null, 404);
        result(put(base + "/address"), stranger, address(), 404);
        result(delete(base + "/address"), stranger, null, 404);
        result(get(base + "/emergency-contacts"), stranger, null, 404);
        result(get(base + "/emergency-contacts/" + contactId), stranger, null, 404);
        result(post(base + "/emergency-contacts"), stranger, contact(), 404);
        result(put(base + "/emergency-contacts/" + contactId), stranger, contact(), 404);
        result(delete(base + "/emergency-contacts/" + contactId), stranger, null, 404);
        result(get("/api/v1/cameras/" + cameraId), stranger, null, 404);
        result(put("/api/v1/cameras/" + cameraId), stranger, camera(profileId), 404);
        result(delete("/api/v1/cameras/" + cameraId), stranger, null, 404);
        result(get("/api/v1/cameras?profileId=" + profileId), stranger, null, 404);
        result(post("/api/v1/cameras"), stranger, camera(profileId), 404);
        assertThat(result(get("/api/v1/profiles"), stranger, null, 200).isEmpty()).isTrue();
        assertThat(result(get("/api/v1/cameras"), stranger, null, 200).isEmpty()).isTrue();
        String strangerProfile = createProfile(stranger);
        result(put("/api/v1/cameras/" + cameraId), owner, camera(strangerProfile), 404);
        result(put("/api/v1/profiles/" + strangerProfile + "/emergency-contacts/" + contactId), stranger, contact(), 404);
        result(get("/api/v1/cameras/" + cameraId), owner, null, 200);
    }

    @Test
    void supportsUpdatesAndDeletesWithDatabaseCascade() throws Exception {
        String token = account("crud@example.com");
        String id = createProfile(token);
        Map<String, Object> updated = profile();
        updated.put("fullName", "Ho so da cap nhat");
        assertThat(result(put("/api/v1/profiles/" + id), token, updated, 200).path("fullName").asText()).isEqualTo("Ho so da cap nhat");
        String base = "/api/v1/profiles/" + id;
        result(put(base + "/address"), token, address(), 200);
        Map<String, Object> newAddress = address();
        newAddress.put("addressLine", "34 Duong B");
        result(put(base + "/address"), token, newAddress, 200);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM monitoring_addresses", Integer.class)).isEqualTo(1);
        result(delete(base + "/address"), token, null, 204);
        result(get(base + "/address"), token, null, 404);
        result(put(base + "/address"), token, address(), 200);
        String contactId = result(post(base + "/emergency-contacts"), token, contact(), 201).path("id").asText();
        Map<String, Object> newContact = contact();
        newContact.put("priority", 2);
        assertThat(result(put(base + "/emergency-contacts/" + contactId), token, newContact, 200).path("priority").asInt()).isEqualTo(2);
        result(delete(base + "/emergency-contacts/" + contactId), token, null, 204);
        result(post(base + "/emergency-contacts"), token, contact(), 201);
        String cameraId = result(post("/api/v1/cameras"), token, camera(id), 201).path("id").asText();
        Map<String, Object> disabled = camera(id);
        disabled.put("enabled", false);
        disabled.remove("username");
        disabled.remove("password");
        JsonNode response = result(put("/api/v1/cameras/" + cameraId), token, disabled, 200);
        assertThat(response.path("status").asText()).isEqualTo("DISABLED");
        assertThat(response.path("credentialsConfigured").asBoolean()).isFalse();
        result(delete("/api/v1/cameras/" + cameraId), token, null, 204);
        result(get("/api/v1/cameras/" + cameraId), token, null, 404);
        result(post("/api/v1/cameras"), token, camera(id), 201);
        result(delete(base), token, null, 204);
        for (String table : List.of("care_profiles", "monitoring_addresses", "emergency_contacts", "cameras"))
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class)).isZero();
    }

    @Test
    void authenticationRejectsExpiredInvalidAndMissingTokens() throws Exception {
        result(get("/api/v1/profiles"), null, null, 401);
        result(get("/api/v1/cameras"), "invalid-token", null, 401);
        result(get("/api/v1/auth/me"), "a".repeat(43), null, 401);
        String token = account("expired@example.com");
        jdbc.update("UPDATE auth_sessions SET expires_at = ?", java.sql.Timestamp.from(java.time.Instant.now().minusSeconds(60)));
        result(get("/api/v1/auth/me"), token, null, 401);
    }

    @Test
    void emailNormalizationDuplicateRegistrationAndWrongPassword() throws Exception {
        account("Son@Example.com");
        result(post("/api/v1/auth/register"), null, Map.of("fullName", "Other", "email", "son@example.com", "password", "Password123!"), 409);
        JsonNode loggedIn = result(post("/api/v1/auth/login"), null, Map.of("email", "SON@example.com", "password", "Password123!"), 200);
        assertThat(loggedIn.path("user").path("email").asText()).isEqualTo("son@example.com");
        assertThat(loggedIn.path("user").has("passwordHash")).isFalse();
        result(post("/api/v1/auth/login"), null, Map.of("email", "son@example.com", "password", "WrongPassword"), 401);
        result(post("/api/v1/auth/login"), null, Map.of("email", "absent@example.com", "password", "WrongPassword"), 401);
        result(post("/api/v1/auth/register"), null, Map.of("fullName", "Test", "email", "bad@example.com", "password", "short"), 400);
        result(post("/api/v1/auth/register"), null, Map.of("fullName", "Test", "email", "bad@example.com", "password", "ắ".repeat(30)), 400);
    }

    @Test
    void validatesProfilesAddressesContactsAndMalformedJson() throws Exception {
        String token = account("validation@example.com");
        Map<String, Object> invalid = profile();
        invalid.put("fullName", " ");
        JsonNode error = result(post("/api/v1/profiles"), token, invalid, 400);
        assertThat(error.path("errors").has("fullName")).isTrue();
        invalid = profile(); invalid.put("dateOfBirth", "2999-01-01");
        result(post("/api/v1/profiles"), token, invalid, 400);
        invalid = profile(); invalid.put("ageGroup", "UNKNOWN");
        result(post("/api/v1/profiles"), token, invalid, 400);
        result(get("/api/v1/profiles/not-a-uuid"), token, null, 400);
        mvc.perform(post("/api/v1/profiles").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{broken")).andExpect(status().isBadRequest());
        String id = createProfile(token);
        Map<String, Object> invalidAddress = address(); invalidAddress.put("latitude", 999);
        result(put("/api/v1/profiles/" + id + "/address"), token, invalidAddress, 400);
        invalidAddress = address(); invalidAddress.remove("longitude");
        result(put("/api/v1/profiles/" + id + "/address"), token, invalidAddress, 400);
        Map<String, Object> invalidContact = contact(); invalidContact.put("phone", "abcdefg");
        result(post("/api/v1/profiles/" + id + "/emergency-contacts"), token, invalidContact, 400);
        invalidContact = contact(); invalidContact.put("priority", 0);
        result(post("/api/v1/profiles/" + id + "/emergency-contacts"), token, invalidContact, 400);
    }

    @Test
    void validatesCameraSourcesAndDerivesOwnerFromToken() throws Exception {
        String token = account("camera@example.com");
        String id = createProfile(token);
        for (String url : List.of("http://192.168.1.50/video", "rtsp://user:secret@192.168.1.50/live",
                "rtsp://", "rtsp://192.168.1.50:70000/live", "rtsp://192.168.1.50/live#fragment")) {
            Map<String, Object> invalid = camera(id); invalid.put("streamUrl", url);
            JsonNode error = result(post("/api/v1/cameras"), token, invalid, 400);
            assertThat(error.toString()).doesNotContain("user:secret");
        }
        Map<String, Object> invalid = camera(id); invalid.remove("password");
        result(post("/api/v1/cameras"), token, invalid, 400);
        Map<String, Object> request = camera(id);
        String fakeOwner = UUID.randomUUID().toString();
        request.put("ownerAccountId", fakeOwner);
        JsonNode camera = result(post("/api/v1/cameras"), token, request, 201);
        assertThat(camera.path("ownerAccountId").asText()).isNotEqualTo(fakeOwner);
        Map<String, Object> unicodeSource = camera(id);
        unicodeSource.put("streamUrl", "rtsp://192.168.1.50/" + "ắ".repeat(400));
        result(post("/api/v1/cameras"), token, unicodeSource, 400);
    }

    @Test
    void cipherUsesRandomNoncesAndRejectsWrongCameraContext() {
        String first = cipher.encrypt("secret", "camera-a:password");
        assertThat(cipher.encrypt("secret", "camera-a:password")).isNotEqualTo(first);
        assertThat(cipher.decrypt(first, "camera-a:password")).isEqualTo("secret");
        assertThatThrownBy(() -> cipher.decrypt(first, "camera-b:password")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new CameraSecretCipher("not-a-key")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> cipher.decrypt("v1:broken", "camera-a:password")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void credentialObjectsDoNotExposePasswordsOrTokensToDiagnosticLogging() {
        var login = new com.app_theo_doi_suc_khoe.auth.AuthDtos.LoginRequest("user@example.com", "private-password");
        var registration = new com.app_theo_doi_suc_khoe.auth.AuthDtos.RegisterRequest("User", "user@example.com", "private-password");
        var authResponse = new com.app_theo_doi_suc_khoe.auth.AuthDtos.AuthResponse("private-token", "Bearer", java.time.Instant.now(), null);
        var camera = new com.app_theo_doi_suc_khoe.camera.CameraDtos.CameraRequest(UUID.randomUUID(), "Camera", "rtsp://private-source/live", "private-user", "private-password", true);
        assertThat(login.toString() + registration + authResponse + camera).doesNotContain("private-");
    }

    @Test
    void allowsConfiguredBrowserOriginAndRejectsUnknownOrigin() throws Exception {
        mvc.perform(options("/api/v1/profiles").header("Origin", "http://localhost:5173")
                .header("Access-Control-Request-Method", "GET").header("Access-Control-Request-Headers", "Authorization"))
                .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
        mvc.perform(options("/api/v1/profiles").header("Origin", "https://unknown.example")
                .header("Access-Control-Request-Method", "GET")).andExpect(status().isForbidden());
    }

    private String account(String email) throws Exception {
        result(post("/api/v1/auth/register"), null, Map.of("fullName", "Pham Thanh Son", "email", email, "password", "Password123!"), 201);
        return login(email);
    }

    private String login(String email) throws Exception {
        return result(post("/api/v1/auth/login"), null, Map.of("email", email, "password", "Password123!"), 200).path("accessToken").asText();
    }

    private String createProfile(String token) throws Exception {
        return result(post("/api/v1/profiles"), token, profile(), 201).path("id").asText();
    }

    private JsonNode result(MockHttpServletRequestBuilder request, String token, Object body, int expected) throws Exception {
        if (token != null) request.header("Authorization", "Bearer " + token);
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        MvcResult result = mvc.perform(request).andExpect(status().is(expected)).andReturn();
        String response = result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        return response.isEmpty() ? json.nullNode() : json.readTree(response);
    }

    private Map<String, Object> profile() {
        return new HashMap<>(Map.of("fullName", "Nguyen Van A", "dateOfBirth", "1955-06-15", "ageGroup", "ELDERLY",
                "gender", "MALE", "medicalNotes", "Thong tin do gia dinh khai bao"));
    }

    private Map<String, Object> address() {
        return new HashMap<>(Map.of("addressLine", "12 Duong A", "ward", "Phuong A", "province", "TP Ho Chi Minh",
                "countryCode", "VN", "latitude", 10.762622, "longitude", 106.660172));
    }

    private Map<String, Object> contact() {
        return new HashMap<>(Map.of("fullName", "Nguoi than", "phone", "+84901234567", "relationship", "Con", "priority", 1));
    }

    private Map<String, Object> camera(String profileId) {
        return new HashMap<>(Map.of("profileId", profileId, "name", "Camera phong khach",
                "streamUrl", "rtsp://192.168.1.50:554/stream1", "username", "camera-user", "password", "camera-secret", "enabled", true));
    }
}
