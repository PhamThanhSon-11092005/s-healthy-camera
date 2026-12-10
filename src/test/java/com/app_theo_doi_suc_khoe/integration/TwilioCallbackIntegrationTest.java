package com.app_theo_doi_suc_khoe.integration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.util.ReflectionTestUtils;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@TestPropertySource(properties={
        "app.monitor.voice-mode=twilio",
        "app.monitor.twilio.account=ACaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
        "app.monitor.twilio.key-id=SKaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
        "app.monitor.twilio.key-secret=unit-test-only",
        "app.monitor.twilio.auth-token=fixture-signing-token-not-a-secret",
        "app.monitor.twilio.from=+12025550123",
        "app.monitor.twilio.callback-origin=https://voice.example.test",
        "app.monitor.voice-dispatch-delay=PT1H",
        "app.monitor.call-delay=PT1H"
})
class TwilioCallbackIntegrationTest extends NewModulesTestSupport {
    private static final String ACCOUNT = "ACaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    private static final String ORIGIN = "https://voice.example.test";
    @Autowired ApplicationContext context;

    @Test
    void rendersVietnameseSpeechAndDtmfWithoutContactingTwilio() {
        UUID call = UUID.randomUUID();
        String xml = ReflectionTestUtils.invokeMethod(context.getBean("twilioVoice"), "twiml", call,
                "Camera phòng khách phát hiện bà Lan & An có dấu hiệu té ngã lúc 9 giờ 15 phút. Bấm phím 1.");
        assertThat(xml).contains("input=\"dtmf\" numDigits=\"1\"", "language=\"vi-VN\"",
                "Google.vi-VN-Standard-A", "bà Lan &amp; An", "9 giờ 15 phút", "/" + call + "/digit");
    }

    @Test
    void verifiesCallbacksAndPreservesDigitConfirmationWhenNotificationsArriveOutOfOrder() throws Exception {
        Account owner = account("voice-owner@example.test");
        UUID camera = UUID.fromString(call(post("/api/v1/cameras"), owner,
                Map.of("name", "Voice fixture", "streamUrl", "rtsp://127.0.0.1:8322/fixture", "enabled", true), 201).path("id").asText());
        UUID alert = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO camera_ai_alerts(id,camera_id,track_id,kind,occurred_at,evidence)
                VALUES(?,?,?,'FALL',?,'{}')
                """, alert, camera, UUID.randomUUID(), Timestamp.from(Instant.now()));
        UUID attempt = UUID.randomUUID();
        String sid = "CAaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
        jdbc.update("""
                INSERT INTO camera_ai_calls(id,alert_id,attempt,phone,message,status,expires_at,provider,provider_state)
                VALUES(?,?,1,'+12025550123','Fixture','AWAITING_DIGIT',?,'twilio','IN_FLIGHT')
                """, attempt, alert, Timestamp.from(Instant.now().plusSeconds(90)));

        String base = "/api/internal/monitor/twilio/" + attempt;
        var digit = Map.of("AccountSid", ACCOUNT, "CallSid", sid, "Digits", "1");
        callback(base + "/digit", digit, "invalid", 401);
        var complete = Map.of("AccountSid", ACCOUNT, "CallSid", sid, "CallStatus", "completed");
        callback(base + "/status", complete, signature(base + "/status", complete), 204);
        callback(base + "/digit", digit, signature(base + "/digit", digit), 200);
        callback(base + "/digit", digit, signature(base + "/digit", digit), 200);
        callback(base + "/status", complete, signature(base + "/status", complete), 204);
        assertThat(jdbc.queryForObject("SELECT status FROM camera_ai_calls WHERE id=?", String.class, attempt)).isEqualTo("COMPLETED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM camera_ai_calls WHERE alert_id=? AND confirmed_at IS NOT NULL", Integer.class, alert)).isEqualTo(1);
    }

    private void callback(String path, Map<String, String> form, String signature, int expected) throws Exception {
        var body = new StringJoiner("&");
        new TreeMap<>(form).forEach((key, value) -> body.add(key + "=" + value));
        mvc.perform(post(path).contentType(MediaType.APPLICATION_FORM_URLENCODED).content(body.toString())
                .header("X-Twilio-Signature", signature)).andExpect(status().is(expected));
    }

    @Test
    void confirmedNoAnswerQueuesOneBackupButAnUncertainSubmissionIsNotResent() throws Exception {
        Account owner = account("voice-backup@example.test");
        String profile = profile(owner);
        String profileApi = "/api/v1/profiles/" + profile;
        call(post(profileApi + "/emergency-contacts"), owner, Map.of(
                "fullName", "First fixture", "phone", "+12025550121", "relationship", "Family", "priority", 1, "voiceConsent", true), 201);
        call(post(profileApi + "/emergency-contacts"), owner, Map.of(
                "fullName", "Backup fixture", "phone", "+12025550122", "relationship", "Family", "priority", 2, "voiceConsent", true), 201);
        UUID camera = UUID.fromString(call(post("/api/v1/cameras"), owner,
                Map.of("name", "Backup fixture", "streamUrl", "rtsp://127.0.0.1:8322/fixture", "enabled", true), 201).path("id").asText());
        call(put("/api/v1/cameras/" + camera + "/monitoring"), owner, Map.of("enabled", true), 200);
        UUID incident = UUID.fromString(call(post(profileApi + "/incidents"), owner, Map.of(
                "title", "Voice fixture", "type", "FALL", "description", "Testing", "important", false,
                "occurredAt", Instant.now().minusSeconds(1).toString()), 201).path("id").asText());

        UUID alert = UUID.randomUUID(), first = UUID.randomUUID();
        String sid = "CAbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";
        jdbc.update("""
                INSERT INTO camera_ai_alerts(id,camera_id,track_id,kind,occurred_at,evidence,incident_id,identified_profile_id)
                VALUES(?,?,?,'FALL',?,'{}',?,?)
                """, alert, camera, UUID.randomUUID(), Timestamp.from(Instant.now()), incident, UUID.fromString(profile));
        jdbc.update("""
                INSERT INTO camera_ai_calls(id,alert_id,attempt,phone,message,status,expires_at,provider,provider_state,provider_call_sid)
                VALUES(?,?,1,'+12025550121','Fixture','AWAITING_DIGIT',?,'twilio','SENT',?)
                """, first, alert, Timestamp.from(Instant.now().plusSeconds(90)), sid);
        String callbackPath = "/api/internal/monitor/twilio/" + first + "/status";
        var noAnswer = Map.of("AccountSid", ACCOUNT, "CallSid", sid, "CallStatus", "no-answer");
        callback(callbackPath, noAnswer, signature(callbackPath, noAnswer), 204);
        callback(callbackPath, noAnswer, signature(callbackPath, noAnswer), 204);
        assertThat(jdbc.queryForList("SELECT status FROM camera_ai_calls WHERE alert_id=? ORDER BY attempt", String.class, alert))
                .containsExactly("NO_RESPONSE", "AWAITING_DIGIT");
        assertThat(jdbc.queryForObject("SELECT phone FROM camera_ai_calls WHERE alert_id=? AND attempt=2", String.class, alert))
                .isEqualTo("+12025550122");

        jdbc.update("""
                UPDATE camera_ai_calls SET provider_state='UNKNOWN', expires_at=? WHERE alert_id=? AND attempt=2
                """, Timestamp.from(Instant.now().minusSeconds(1)), alert);
        ReflectionTestUtils.invokeMethod(context.getBean("monitorVoice"), "expireCalls");
        assertThat(jdbc.queryForList("SELECT status FROM camera_ai_calls WHERE alert_id=? ORDER BY attempt", String.class, alert))
                .containsExactly("NO_RESPONSE", "CANCELLED");
    }

    private static String signature(String path, Map<String, String> form) throws Exception {
        var text = new StringBuilder(ORIGIN + path);
        new TreeMap<>(form).forEach((key, value) -> text.append(key).append(value));
        Mac mac = Mac.getInstance("HmacSHA1");
        mac.init(new SecretKeySpec("fixture-signing-token-not-a-secret".getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
        return Base64.getEncoder().encodeToString(mac.doFinal(text.toString().getBytes(StandardCharsets.UTF_8)));
    }
}

