package com.app_theo_doi_suc_khoe.integration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Callable;
import java.sql.Timestamp;
import java.time.Instant;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

@TestPropertySource(properties={"app.push.mode=mock", "app.push.delay=PT1H"})
class CareCompletionIntegrationTest extends NewModulesTestSupport {
    @Autowired ApplicationContext context;

    @Test
    void sosRetryDeduplicatesNotificationsAndPushAndRevokedViewerLosesAccess() throws Exception {
        Account owner = account("care-owner@example.test");
        Account member = account("care-member@example.test");
        Account outsider = account("care-outsider@example.test");
        String profile = profile(owner);
        share(owner, profile, "care-member@example.test");
        String endpoint = "https://fcm.googleapis.com/fcm/send/browser-fixture";
        call(put("/api/v1/browser-push"), member, Map.of("endpoint", endpoint), 204);
        call(put("/api/v1/browser-push"), member, Map.of("endpoint", endpoint), 204);
        call(put("/api/v1/browser-push"), member, Map.of("endpoint", "http://127.0.0.1/service"), 400);
        assertThat(call(get("/api/v1/browser-push"), outsider, null, 200).path("subscribed").asBoolean()).isFalse();

        String route = "/api/v1/profiles/" + profile + "/sos-requests";
        String idempotency = UUID.randomUUID().toString();
        var request = Map.of("message", "Fixture requested help");
        String id;
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<String> submit = () -> call(post(route).header("Idempotency-Key", idempotency), owner, request, 201).path("id").asText();
            var attempts = executor.invokeAll(List.of(submit, submit));
            id = attempts.getFirst().get();
            assertThat(attempts.getLast().get()).isEqualTo(id);
        }
        call(post(route).header("Idempotency-Key", idempotency), owner, Map.of("message", "Different payload"), 409);
        call(get(route + "/" + id), outsider, null, 404);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM browser_push_deliveries", Integer.class)).isEqualTo(1);
        ReflectionTestUtils.invokeMethod(context.getBean("browserPush"), "process");
        assertThat(jdbc.queryForObject("SELECT status FROM browser_push_deliveries", String.class)).isEqualTo("DONE");
        try (var executor = Executors.newFixedThreadPool(2)) {
            List<Callable<String>> requestsToAccept = List.of(
                    () -> call(post(route + "/" + id + "/acknowledge"), member, null, 200).path("acknowledgedBy").asText(),
                    () -> call(post(route + "/" + id + "/acknowledge"), owner, null, 200).path("acknowledgedBy").asText());
            var results = executor.invokeAll(requestsToAccept);
            assertThat(results.getFirst().get()).isEqualTo(results.getLast().get());
        }

        call(delete("/api/v1/profiles/" + profile + "/caregivers/" + member.id()), owner, null, 204);
        call(get(route + "/" + id), member, null, 404);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM browser_push_deliveries", Integer.class)).isZero();
        call(post("/api/v1/auth/logout"), member, null, 204);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM browser_push_subscriptions", Integer.class)).isZero();
    }

    @Test
    void staleInFlightPushRecoversWithinAttemptLimit() throws Exception {
        Account owner = account("push-recovery-owner@example.test");
        Account member = account("push-recovery-member@example.test");
        String profile = profile(owner);
        share(owner, profile, "push-recovery-member@example.test");
        call(put("/api/v1/browser-push"), member,
                Map.of("endpoint", "https://fcm.googleapis.com/fcm/send/recovery-fixture"), 204);
        String route = "/api/v1/profiles/" + profile + "/sos-requests";
        for (int attempt : List.of(1, 3)) {
            String id = call(post(route), owner, Map.of("message", "Mock fixture " + attempt), 201).path("id").asText();
            jdbc.update("""
                    UPDATE browser_push_deliveries SET status='SENDING', attempt=?, due_at=?
                    WHERE notification_id IN (SELECT id FROM care_notifications WHERE resource_id=?)
                    """, attempt, Timestamp.from(Instant.now().minusSeconds(120)), UUID.fromString(id));
        }
        ReflectionTestUtils.invokeMethod(context.getBean("browserPush"), "process");
        ReflectionTestUtils.invokeMethod(context.getBean("browserPush"), "process");
        assertThat(jdbc.queryForList("SELECT status FROM browser_push_deliveries ORDER BY attempt", String.class))
                .containsExactly("DONE", "FAILED");
        assertThat(jdbc.queryForList("SELECT attempt FROM browser_push_deliveries ORDER BY attempt", Integer.class))
                .containsExactly(2, 3);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM care_notifications
                WHERE recipient_id=? AND kind='SOS_REQUESTED' AND read_at IS NULL
                """, Integer.class, member.id()))
                .isEqualTo(2);
    }

    @Test
    void familyModeHidesShiftsAndMedicationIntakeDoesNotCrossProfileBoundaries() throws Exception {
        Account owner = account("family-features@example.test");
        String profile = profile(owner);
        assertThat(call(get("/api/v1/care-features"), owner, null, 200).path("institutionalCareEnabled").asBoolean()).isFalse();
        call(get("/api/v1/profiles/" + profile + "/shifts"), owner, null, 404);
        call(get("/api/v1/profiles/" + profile + "/medication-intakes/" + UUID.randomUUID()), owner, null, 404);
    }
}

