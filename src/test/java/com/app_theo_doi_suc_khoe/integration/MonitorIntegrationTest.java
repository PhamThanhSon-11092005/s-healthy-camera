package com.app_theo_doi_suc_khoe.integration;

import com.app_theo_doi_suc_khoe.camera.CameraStreamingService;
import com.app_theo_doi_suc_khoe.camera.MediaMtxClient;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@TestPropertySource(properties = {
        "app.monitor.key=monitor-fixture-key-for-integration-tests",
        "app.monitor.camera-id=4a102acc-cb76-499f-a2f0-1ca43bdd4dc8",
        "app.monitor.allow-replay=true",
        "app.monitor.voice-mode=mock",
        "app.monitor.mock-callback-key=voice-fixture-key-for-integration-tests",
        "app.monitor.call-delay=PT1H",
        "app.streaming.cleanup-delay=PT1H"
})
class MonitorIntegrationTest extends NewModulesTestSupport {
    private static final String KEY = "monitor-fixture-key-for-integration-tests";
    private static final String CALL_KEY = "voice-fixture-key-for-integration-tests";
    private static final UUID CAMERA = UUID.fromString("4a102acc-cb76-499f-a2f0-1ca43bdd4dc8");
    private static final String CAM = "/api/v1/cameras/" + CAMERA;
    private static final String WORKER = "/api/internal/monitor/" + CAMERA;
    private static final String ALERTS = "/api/v1/ai-alerts";
    @MockitoBean MediaMtxClient media;
    @Autowired CameraStreamingService streaming;

    @Test
    void knownFallContinuesOnceAndMockCallFallsBackSeparatelyFromAcknowledgement() throws Exception {
        var owner = account("monitor-owner@example.test");
        var member = account("monitor-member@example.test");
        String profile = profile(owner);
        camera(owner);
        String profileApi = "/api/v1/profiles/" + profile;
        call(post(profileApi + "/emergency-contacts"), owner, contact("0912345678", 1), 201);
        call(post(profileApi + "/emergency-contacts"), owner, contact("+84987654321", 2), 201);
        var descriptor = Collections.nCopies(128, 0.1f);
        call(put("/api/v1/family/face-templates/" + profile), owner, Map.of("descriptors", List.of(descriptor), "consent", true), 204);
        call(post(CAM + "/viewers"), owner, Map.of("email", "monitor-member@example.test"), 204);
        String lease = enableAndLease(owner, true);
        assertThat(call(post(lease + "/recognize").header("X-Monitor-Key", KEY), null,
                Map.of("descriptors", List.of(descriptor)), 200).get(0).asText()).isEqualTo(profile);

        UUID fall = UUID.randomUUID();
        UUID track = UUID.randomUUID();
        Map<String, Object> detection = detection(fall, track, "FALL", profile, null);
        assertThat(event(lease, detection).path("duplicate").asBoolean()).isFalse();
        assertThat(event(lease, detection).path("duplicate").asBoolean()).isTrue();
        UUID continued = UUID.randomUUID();
        assertThat(event(lease, detection(continued, track, "IMMOBILITY", profile, fall))
                .path("alertId").asText()).isEqualTo(fall.toString());
        assertThat(event(lease, detection(continued, track, "IMMOBILITY", profile, fall))
                .path("duplicate").asBoolean()).isTrue();
        var seen = call(get(ALERTS), member, null, 200).get(0);
        assertThat(seen.path("profileName").isNull()).isTrue();
        assertThat(seen.path("calls").size()).isZero();
        assertThat(seen.path("continuedAt").isNull()).isFalse();
        call(post(ALERTS + "/" + fall + "/acknowledge"), member, null, 404);

        share(owner, profile, "monitor-member@example.test");
        var first = call(get(ALERTS), member, null, 200).get(0);
        assertThat(first.path("profileName").asText()).isEqualTo("Test Elder");
        assertThat(first.path("calls").size()).isEqualTo(1);
        String callId = first.path("calls").get(0).path("id").asText();
        assertThat(jdbc.queryForObject("SELECT phone FROM camera_ai_calls WHERE id=?", String.class, UUID.fromString(callId)))
                .isEqualTo("+84912345678");
        assertThat(jdbc.queryForObject("SELECT message FROM camera_ai_calls WHERE id=?", String.class, UUID.fromString(callId)))
                .contains("Camera gia đình phát hiện Test Elder có dấu hiệu té ngã lúc", "Bấm phím 1");
        callback(callId, "1", "invalid", 401);
        callback(callId, "0", signature(callId, "0"), 204);
        var calls = call(get(ALERTS), owner, null, 200).get(0).path("calls");
        assertThat(calls.size()).isEqualTo(2);
        assertThat(calls.get(0).path("status").asText()).isEqualTo("NO_RESPONSE");
        String next = calls.get(1).path("id").asText();
        callback(next, "1", signature(next, "1"), 204);
        callback(next, "1", signature(next, "1"), 204);

        var received = call(get(ALERTS), owner, null, 200).get(0);
        assertThat(received.path("status").asText()).isEqualTo("OPEN");
        assertThat(received.path("calls").get(1).path("confirmedAt").isNull()).isFalse();
        assertThat(received.path("calls").size()).isEqualTo(2);
        var accepted = call(post(ALERTS + "/" + fall + "/acknowledge"), member, null, 200);
        assertThat(accepted.path("status").asText()).isEqualTo("ACKNOWLEDGED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM care_incidents WHERE profile_id=?", Integer.class, UUID.fromString(profile))).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM incident_events WHERE incident_id=?", Integer.class,
                UUID.fromString(accepted.path("incidentId").asText()))).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM care_notifications WHERE kind='INCIDENT_OPENED'",
                Integer.class)).isEqualTo(1);
        call(delete(CAM + "/viewers/" + member.id()), owner, null, 204);
        assertThat(call(get(ALERTS), member, null, 200).size()).isZero();
        call(post(ALERTS + "/" + fall + "/acknowledge"), member, null, 404);
    }

    @Test
    void unknownFallUsesHouseholdFallbackAndLateConfirmationCancelsBackupAfterMonitoringStops() throws Exception {
        var owner = account("fallback-owner@example.test");
        var outsider = account("fallback-outsider@example.test");
        String profile = profile(owner);
        String outsideProfile = profile(outsider);
        camera(owner);
        String path = "/api/v1/profiles/" + profile + "/emergency-contacts";
        call(post(path), owner, contact("0912345671", 1), 201);
        var fallback = new HashMap<>(contact("0912345672", 3));
        fallback.put("cameraFallback", true);
        call(post(path), owner, fallback, 201);
        fallback.put("phone", "0912345673");
        fallback.put("priority", 4);
        call(post(path), owner, fallback, 201);
        fallback.put("phone", "0912345674");
        fallback.put("priority", 1);
        call(post("/api/v1/profiles/" + outsideProfile + "/emergency-contacts"), outsider, fallback, 201);

        String lease = enableAndLease(owner, false);
        UUID id = UUID.randomUUID();
        var detection = detection(id, UUID.randomUUID(), "FALL", null, null);
        event(lease, detection);
        assertThat(event(lease, detection).path("duplicate").asBoolean()).isTrue();
        var alert = call(get(ALERTS), owner, null, 200).get(0);
        assertThat(alert.path("profileName").isNull()).isTrue();
        assertThat(alert.path("voiceState").asText()).isEqualTo("PENDING");
        String first = alert.path("calls").get(0).path("id").asText();
        assertThat(jdbc.queryForObject("SELECT phone FROM camera_ai_calls WHERE id=?", String.class, UUID.fromString(first)))
                .isEqualTo("+84912345672");
        assertThat(jdbc.queryForObject("SELECT message FROM camera_ai_calls WHERE id=?", String.class, UUID.fromString(first)))
                .contains("một người có dấu hiệu té ngã lúc", "Vui lòng kiểm tra gia đình ngay").doesNotContain("Test Elder");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM care_notifications WHERE kind='CAMERA_AI_ALERT' AND resource_id=?",
                Integer.class, id)).isEqualTo(1);
        call(put(CAM), owner, cameraBody(false), 200);
        callback(first, "0", signature(first, "0"), 204);
        callback(first, "1", signature(first, "1"), 204);
        var checked = call(put(ALERTS + "/" + id + "/check-result"), owner, Map.of("result", "Đã đến kiểm tra"), 200);
        assertThat(checked.path("voiceState").asText()).isEqualTo("CONFIRMED");
        assertThat(checked.path("calls").get(1).path("status").asText()).isEqualTo("CANCELLED");
        assertThat(checked.path("checkedAt").isNull()).isFalse();
        assertThat(checked.path("acknowledgedAt").isNull()).isTrue();
    }

    @Test
    void delayedAndRecoveredEventsAreStoredWithoutPlacingLateCalls() throws Exception {
        var owner = account("historical-monitor-owner@example.test");
        String profile = profile(owner);
        camera(owner);
        var fallback = new HashMap<>(contact("0912345678", 1));
        fallback.put("cameraFallback", true);
        call(post("/api/v1/profiles/" + profile + "/emergency-contacts"), owner, fallback, 201);
        String lease = enableAndLease(owner, true);
        UUID late = UUID.randomUUID(), recovered = UUID.randomUUID(), live = UUID.randomUUID();
        var lateBody = detection(late, UUID.randomUUID(), "FALL", null, null);
        lateBody.put("occurredAt", Instant.now().minusSeconds(120).toString());
        assertThat(event(lease, lateBody).path("duplicate").asBoolean()).isFalse();
        var recoveredBody = detection(recovered, UUID.randomUUID(), "FALL", null, null);
        recoveredBody.put("occurredAt", Instant.now().minusSeconds(10).toString());
        recoveredBody.put("historyOnly", true);
        assertThat(event(lease, recoveredBody).path("duplicate").asBoolean()).isFalse();
        assertThat(event(lease, recoveredBody).path("duplicate").asBoolean()).isTrue();
        var liveBody = detection(live, UUID.randomUUID(), "FALL", null, null);
        event(lease, liveBody);
        liveBody.put("historyOnly", true);
        assertThat(event(lease, liveBody).path("duplicate").asBoolean()).isTrue();

        for (UUID id : List.of(late, recovered)) {
            assertThat(jdbc.queryForObject("SELECT voice_state FROM camera_ai_alerts WHERE id=?", String.class, id))
                    .isEqualTo("HISTORICAL");
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM care_notifications WHERE resource_id=?",
                    Integer.class, id)).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM camera_ai_calls WHERE alert_id=?",
                    Integer.class, id)).isZero();
        }
        assertThat(jdbc.queryForObject("SELECT voice_state FROM camera_ai_alerts WHERE id=?", String.class, live))
                .isEqualTo("PENDING");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM camera_ai_calls WHERE alert_id=?",
                Integer.class, live)).isEqualTo(1);
        assertThat(call(get(ALERTS), owner, null, 200).get(0).path("id").asText()).isEqualTo(recovered.toString());
        call(post(ALERTS + "/" + recovered + "/acknowledge"), owner, null, 200);
        assertThat(call(get(ALERTS), owner, null, 200).get(0).path("id").asText()).isEqualTo(recovered.toString());
        call(put(ALERTS + "/" + recovered + "/check-result"), owner, Map.of("result", "Fixture reviewed"), 200);
        call(put(ALERTS + "/" + late + "/check-result"), owner, Map.of("result", "Fixture reviewed"), 200);
        assertThat(call(get(ALERTS), owner, null, 200).get(0).path("id").asText()).isEqualTo(live.toString());
    }

    @Test
    void concurrentRetriesCreateOneAlertNotificationAndCall() throws Exception {
        var owner = account("concurrent-monitor-owner@example.test");
        String profile = profile(owner);
        camera(owner);
        var fallback = new HashMap<>(contact("0912345678", 1));
        fallback.put("cameraFallback", true);
        call(post("/api/v1/profiles/" + profile + "/emergency-contacts"), owner, fallback, 201);
        String lease = enableAndLease(owner, true);
        UUID id = UUID.randomUUID();
        var detection = detection(id, UUID.randomUUID(), "FALL", null, null);
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);

        try (var threads = Executors.newFixedThreadPool(2)) {
            Callable<JsonNode> send = () -> {
                ready.countDown();
                assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
                return event(lease, detection);
            };
            var first = threads.submit(send);
            var second = threads.submit(send);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            JsonNode left = first.get(15, TimeUnit.SECONDS);
            JsonNode right = second.get(15, TimeUnit.SECONDS);
            assertThat(List.of(left.path("alertId").asText(), right.path("alertId").asText()))
                    .containsOnly(id.toString());
            assertThat(List.of(left.path("duplicate").asBoolean(), right.path("duplicate").asBoolean()))
                    .containsExactlyInAnyOrder(false, true);
        }

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM camera_ai_alerts WHERE id=?", Integer.class, id)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM camera_ai_alert_events WHERE alert_id=?", Integer.class, id)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM camera_ai_calls WHERE alert_id=?", Integer.class, id)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM care_notifications WHERE kind='CAMERA_AI_ALERT' AND resource_id=?",
                Integer.class, id)).isEqualTo(1);
    }

    @Test
    void unknownAlertCanBeLinkedOnlyByCameraOwnerToOwnedProfile() throws Exception {
        var owner = account("unknown-owner@example.test");
        var other = account("unknown-other@example.test");
        String ownedProfile = profile(owner);
        String otherProfile = profile(other);
        camera(owner);
        call(post(CAM + "/viewers"), owner, Map.of("email", "unknown-other@example.test"), 204);
        String lease = enableAndLease(owner, true);
        UUID event = UUID.randomUUID();
        event(lease, detection(event, UUID.randomUUID(), "IMMOBILITY", otherProfile, null));
        String href = ALERTS + "/" + event;
        var unknown = call(get(ALERTS), owner, null, 200).get(0);
        assertThat(unknown.path("profileId").isNull()).isTrue();
        assertThat(unknown.path("voiceState").asText()).isEqualTo("NO_CONTACT");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM care_incidents", Integer.class)).isZero();
        call(put(href + "/profile"), other, Map.of("profileId", otherProfile), 404);
        call(put(href + "/profile"), owner, Map.of("profileId", otherProfile), 404);
        call(post(href + "/acknowledge"), owner, null, 200);
        assertThat(call(put(href + "/profile"), owner, Map.of("profileId", ownedProfile), 200)
                .path("status").asText()).isEqualTo("ACKNOWLEDGED");
        assertThat(call(put(href + "/profile"), owner, Map.of("profileId", ownedProfile), 200)
                .path("profileId").asText()).isEqualTo(ownedProfile);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM care_incidents", Integer.class)).isEqualTo(1);
    }

    @Test
    void liveLeaseFollowsCameraStateAndKeepsMediaIndependentOfBrowser() throws Exception {
        var owner = account("lease-owner@example.test");
        var other = account("lease-other@example.test");
        String profile = profile(owner);
        var descriptor = Collections.nCopies(128, 0.1f);
        String enrollment = "/api/v1/family/face-templates/" + profile;
        call(put(enrollment), owner, Map.of("descriptors", List.of(descriptor), "consent", true), 204);
        camera(owner);
        jdbc.update("UPDATE cameras SET monitor_enabled=FALSE WHERE id=?", CAMERA);
        call(put(CAM + "/monitoring"), other, Map.of("enabled", true), 404);
        call(post(WORKER + "/lease"), null, null, 401);
        assertThat(call(get(CAM + "/monitoring"), owner, null, 200).path("enabled").asBoolean()).isTrue();
        String lease = WORKER + "/leases/" + call(post(WORKER + "/lease").header("X-Monitor-Key", KEY),
                null, null, 200).path("id").asText();
        verify(media).configure(any());
        call(post(WORKER + "/lease").header("X-Monitor-Key", KEY), null, null, 409);

        var browser = call(post(CAM + "/stream-sessions"), owner, null, 201);
        long frameTime = Instant.now().minusMillis(300).toEpochMilli();
        var landmarks = java.util.stream.IntStream.range(0, 33)
                .mapToObj(index -> Map.of("index", index, "x", 0.5, "y", 0.3)).toList();
        var observation = Map.of("phase", "OBSERVED", "synchronizedMedia", true, "frame", Map.of("mediaTimeMs", frameTime,
                "poses", List.of(Map.of("profileId", profile, "points", landmarks))));
        call(post(lease + "/observation"), null, observation, 401);
        call(post(lease + "/observation").header("X-Monitor-Key", KEY), null, observation, 204);
        String pose = CAM + "/stream-sessions/" + browser.path("id").asText() + "/pose";
        String streamToken = browser.path("streamToken").asText();
        assertThat(call(get(CAM + "/monitoring/status"), owner, null, 200).path("workerStatus").asText()).isEqualTo("OBSERVED");
        var displayed = call(get(pose).param("mediaTimeMs", Long.toString(frameTime)).header("X-Stream-Token", streamToken),
                owner, null, 200);
        assertThat(displayed.path("mediaTimeMs").asLong()).isEqualTo(frameTime);
        assertThat(displayed.path("poses").get(0).path("profileName").asText()).isEqualTo("Test Elder");
        assertThat(displayed.path("poses").get(0).path("points").size()).isEqualTo(33);
        assertThat(displayed.path("poses").get(0).has("profileId")).isFalse();
        call(put(enrollment + "/settings"), other, Map.of("enabled", false), 404);
        call(put(enrollment + "/settings"), owner, Map.of("enabled", false), 200);
        assertThat(call(get(pose).param("mediaTimeMs", Long.toString(frameTime)).header("X-Stream-Token", streamToken),
                owner, null, 200).path("poses").get(0).path("profileName").isNull()).isTrue();
        assertThat(call(post(lease + "/recognize").header("X-Monitor-Key", KEY), null,
                Map.of("descriptors", List.of(descriptor)), 200).get(0).isNull()).isTrue();
        call(get(pose).param("mediaTimeMs", Long.toString(frameTime - 5000)).header("X-Stream-Token", streamToken),
                owner, null, 204);
        call(get(pose).param("mediaTimeMs", Long.toString(frameTime)).header("X-Stream-Token", streamToken),
                other, null, 404);
        call(delete(CAM + "/stream-sessions/" + browser.path("id").asText()), owner, null, 204);
        call(get(pose).param("mediaTimeMs", Long.toString(frameTime)).header("X-Stream-Token", streamToken),
                owner, null, 410);
        streaming.cleanup();
        verify(media, never()).remove(CAMERA);
        when(media.read(CAMERA, "index.m3u8")).thenReturn(new MediaMtxClient.Media(
                "#EXTM3U\n".getBytes(StandardCharsets.UTF_8), "application/vnd.apple.mpegurl"));
        call(put(CAM + "/monitoring"), owner, Map.of("enabled", false), 409);
        mvc.perform(get(lease + "/hls/index.m3u8").header("X-Monitor-Key", KEY))
                .andExpect(status().isOk()).andExpect(content().string("#EXTM3U\n"));
        call(put(CAM), owner, cameraBody(false), 200);
        assertThat(call(get(CAM + "/monitoring"), owner, null, 200).path("enabled").asBoolean()).isFalse();
        call(get(lease + "/hls/index.m3u8").header("X-Monitor-Key", KEY), null, null, 410);
        call(post(WORKER + "/lease").header("X-Monitor-Key", KEY), null, null, 409);
        streaming.cleanup();
        verify(media).remove(CAMERA);
    }

    private void camera(Account owner) throws Exception {
        String id = call(post("/api/v1/cameras"), owner, cameraBody(true), 201).path("id").asText();
        jdbc.update("UPDATE cameras SET id=? WHERE id=?", CAMERA, UUID.fromString(id));
    }

    private static Map<String, Object> cameraBody(boolean enabled) {
        return Map.of("name", "Camera gia đình", "streamUrl", "rtsp://127.0.0.1:8322/demo", "enabled", enabled);
    }

    private String enableAndLease(Account owner, boolean replay) throws Exception {
        call(put(CAM + "/monitoring"), owner, Map.of("enabled", true), 200);
        String lease = call(post(WORKER + "/lease").param("replay", Boolean.toString(replay))
                .header("X-Monitor-Key", KEY), null, null, 200).path("id").asText();
        return WORKER + "/leases/" + lease;
    }

    private JsonNode event(String lease, Map<String, Object> body) throws Exception {
        return call(post(lease + "/events").header("X-Monitor-Key", KEY), null, body, 200);
    }

    private Map<String, Object> detection(UUID id, UUID track, String kind, String profile, UUID previous) {
        Map<String, Object> body = new HashMap<>();
        body.put("eventId", id);
        body.put("trackId", track);
        body.put("kind", kind);
        body.put("occurredAt", Instant.now().minusSeconds(5).toString());
        body.put("profileId", profile);
        body.put("previousEventId", previous);
        body.put("evidence", Map.of("samples", List.of(Map.of("seconds", 0, "hipPercent", 85,
                "torsoDegrees", 77, "motion", 0.25)), "hipDropTorso", 1.2, "lowSeconds", 0.5, "stillSeconds", 0));
        return body;
    }

    private static Map<String, Object> contact(String phone, int priority) {
        return Map.of("fullName", "Test Contact", "relationship", "Gia đình", "phone", phone, "priority", priority, "voiceConsent", true);
    }

    private void callback(String callId, String digit, String sig, int status) throws Exception {
        call(post("/api/internal/monitor/mock-voice/" + callId).param("digit", digit).header("X-Mock-Signature", sig),
                null, null, status);
    }

    private static String signature(String id, String digit) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(CALL_KEY.getBytes(StandardCharsets.UTF_8), mac.getAlgorithm()));
        return HexFormat.of().formatHex(mac.doFinal((id + ":" + digit).getBytes(StandardCharsets.UTF_8)));
    }
}

