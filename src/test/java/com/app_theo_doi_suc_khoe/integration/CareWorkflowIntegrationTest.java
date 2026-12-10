package com.app_theo_doi_suc_khoe.integration;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import com.app_theo_doi_suc_khoe.notification.CareNotification;
import com.app_theo_doi_suc_khoe.notification.CareNotificationService;
import tools.jackson.databind.*;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "app.features.institutional-care-enabled=true")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CareWorkflowIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired CareNotificationService notifications;

    private record Account(String token, String id) { }

    @BeforeEach
    void resetDatabase() {
        for (String table : List.of("care_notifications", "care_handovers", "care_shifts", "sos_requests", "profile_caregivers",
                "care_diary_entries", "cameras", "emergency_contacts", "monitoring_addresses", "care_profiles", "auth_sessions", "users"))
            jdbc.update("DELETE FROM " + table);
    }

    @Test
    void diarySupportsSharedEditingHistoryFilteringPaginationAndLoginAgain() throws Exception {
        Account owner = account("owner@example.com");
        Account helper = account("helper@example.com");
        String profile = profile(owner);
        share(owner, profile, "helper@example.com");
        String base = base(profile) + "/diary-entries";
        JsonNode first = call(post(base), helper, diary("MEAL", "2026-01-01T01:00:00Z", "  An sang  "), 201);
        String id = first.path("id").asText();
        assertThat(first.path("recordedBy").asText()).isEqualTo(helper.id());
        assertThat(first.path("content").asText()).isEqualTo("An sang");
        call(post(base), owner, diary("SLEEP", "2026-01-02T01:00:00Z", "Ngu ngon"), 201);
        call(post(base), helper, diary("MEAL", "2026-01-03T01:00:00Z", "An trua"), 201);
        JsonNode history = call(get(base).param("size", "1"), owner, null, 200);
        assertThat(history.path("totalElements").asInt()).isEqualTo(3);
        assertThat(history.path("totalPages").asInt()).isEqualTo(3);
        assertThat(history.path("items").get(0).path("content").asText()).isEqualTo("An trua");
        assertThat(call(get(base).param("page", "1").param("size", "1"), owner, null, 200)
                .path("items").get(0).path("category").asText()).isEqualTo("SLEEP");
        JsonNode filtered = call(get(base).param("category", "MEAL").param("from", "2026-01-01T01:00:00Z")
                .param("to", "2026-01-01T01:00:00Z"), helper, null, 200);
        assertThat(filtered.path("totalElements").asInt()).isEqualTo(1);
        assertThat(filtered.path("items").get(0).path("id").asText()).isEqualTo(id);
        JsonNode changed = call(put(base + "/" + id), owner, diary("CONDITION", "2026-01-01T02:00:00Z", "Da cap nhat"), 200);
        assertThat(changed.path("recordedBy").asText()).isEqualTo(helper.id());
        assertThat(changed.path("updatedBy").asText()).isEqualTo(owner.id());
        assertThat(changed.path("createdAt")).isEqualTo(first.path("createdAt"));
        call(post("/api/v1/auth/logout"), helper, null, 204);
        call(get(base), helper, null, 401);
        Account nextSession = login("helper@example.com");
        assertThat(call(get(base + "/" + id), nextSession, null, 200).path("content").asText()).isEqualTo("Da cap nhat");
        call(delete(base + "/" + id), nextSession, null, 204);
        call(get(base + "/" + id), owner, null, 404);
        assertThat(call(get(base).param("page", "10"), owner, null, 200).path("items").isEmpty()).isTrue();
    }

    @Test
    void diaryRejectsInvalidDataAndCrossProfileAccess() throws Exception {
        Account owner = account("owner@example.com");
        Account stranger = account("stranger@example.com");
        String profile = profile(owner);
        String base = base(profile) + "/diary-entries";
        Map<String, Object> valid = diary("ACTIVITY", "2026-01-01T01:00:00Z", "Di bo");
        String id = call(post(base), owner, valid, 201).path("id").asText();
        for (MockHttpServletRequestBuilder request : List.of(get(base), get(base + "/" + id), delete(base + "/" + id)))
            call(request, stranger, null, 404);
        call(post(base), stranger, valid, 404);
        call(put(base + "/" + id), stranger, valid, 404);
        String otherBase = base(profile(owner)) + "/diary-entries/" + id;
        call(get(otherBase), owner, null, 404);
        call(put(otherBase), owner, valid, 404);
        call(delete(otherBase), owner, null, 404);
        call(get(base), null, null, 401);
        for (Map<String, Object> invalid : List.of(diary("OTHER", "2026-01-01T00:00:00Z", " "),
                diary("OTHER", "2999-01-01T00:00:00Z", "Future"), diary("INVALID", "2026-01-01T00:00:00Z", "Bad"),
                diary("OTHER", "invalid-time", "Bad"), diary("OTHER", "2026-01-01T00:00:00Z", "x".repeat(2001))))
            call(post(base), owner, invalid, 400);
        call(post(base), owner, Map.of("category", "OTHER", "content", "Missing time"), 400);
        for (String query : List.of("size=0", "size=101", "page=-1", "category=INVALID", "from=bad",
                "from=2026-02-01T00:00:00Z&to=2026-01-01T00:00:00Z"))
            call(get(base + "?" + query), owner, null, 400);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM care_diary_entries", Integer.class)).isEqualTo(1);
    }

    @Test
    void sharingGrantsLimitedAccessAndRevocationRemovesAccessAndNotifications() throws Exception {
        Account owner = account("owner@example.com");
        Account helper = account("helper@example.com");
        Account stranger = account("stranger@example.com");
        String profile = profile(owner);
        String base = base(profile);
        call(get(base), helper, null, 404);
        call(post(base + "/caregivers"), helper, Map.of("email", "stranger@example.com"), 404);
        share(owner, profile, "HELPER@example.com");
        assertThat(call(get("/api/v1/profiles"), helper, null, 200).get(0).path("ownerAccountId").asText()).isEqualTo(owner.id());
        assertThat(call(get(base + "/caregivers"), helper, null, 200).size()).isEqualTo(2);
        call(get(base), helper, null, 200);
        call(put(base), helper, profileBody(), 404);
        call(delete(base), helper, null, 404);
        call(put(base + "/address"), helper, Map.of("addressLine", "12 A", "ward", "A", "province", "B", "countryCode", "VN"), 404);
        call(post(base + "/caregivers"), helper, Map.of("email", "stranger@example.com"), 404);
        call(delete(base + "/caregivers/" + owner.id()), helper, null, 404);
        call(post(base + "/caregivers"), owner, Map.of("email", "helper@example.com"), 409);
        call(post(base + "/caregivers"), owner, Map.of("email", "owner@example.com"), 400);
        call(post(base + "/caregivers"), owner, Map.of("email", "missing@example.com"), 404);
        call(post(base + "/caregivers"), owner, Map.of("email", "bad-email"), 400);
        call(get(base + "/caregivers"), stranger, null, 404);
        call(post(base + "/sos-requests"), owner, Map.of("message", "Can ho tro"), 201);
        assertThat(call(get("/api/v1/notifications"), helper, null, 200).path("totalElements").asInt()).isEqualTo(1);
        call(delete(base + "/caregivers/" + helper.id()), owner, null, 204);
        call(get(base), helper, null, 404);
        call(get(base + "/diary-entries"), helper, null, 404);
        call(get(base + "/sos-requests"), helper, null, 404);
        call(get(base + "/shifts"), helper, null, 404);
        assertThat(call(get("/api/v1/profiles"), helper, null, 200).isEmpty()).isTrue();
        assertThat(call(get("/api/v1/notifications"), helper, null, 200).path("totalElements").asInt()).isZero();
    }

    @Test
    void sosNotifiesTeamAcknowledgesOnceAndKeepsNotificationsPrivate() throws Exception {
        Account owner = account("owner@example.com");
        Account helper = account("helper@example.com");
        Account stranger = account("stranger@example.com");
        String profile = profile(owner);
        share(owner, profile, "helper@example.com");
        String base = base(profile) + "/sos-requests";
        JsonNode request = call(post(base), owner, Map.of("message", "  Can ho tro ngay  ", "requestedBy", stranger.id()), 201);
        String id = request.path("id").asText();
        assertThat(request.path("requestedBy").asText()).isEqualTo(owner.id());
        assertThat(request.path("status").asText()).isEqualTo("OPEN");
        JsonNode notification = call(get("/api/v1/notifications?unreadOnly=true"), helper, null, 200).path("items").get(0);
        assertThat(notification.path("kind").asText()).isEqualTo("SOS_REQUESTED");
        assertThat(notification.path("resourceId").asText()).isEqualTo(id);
        String notificationId = notification.path("id").asText();
        call(put("/api/v1/notifications/" + notificationId + "/read"), stranger, null, 404);
        JsonNode read = call(put("/api/v1/notifications/" + notificationId + "/read"), helper, null, 200);
        assertThat(read.path("readAt").isNull()).isFalse();
        assertThat(call(put("/api/v1/notifications/" + notificationId + "/read"), helper, null, 200).path("readAt")).isEqualTo(read.path("readAt"));
        assertThat(call(get("/api/v1/notifications?unreadOnly=true"), helper, null, 200).path("totalElements").asInt()).isZero();
        JsonNode acknowledged = call(post(base + "/" + id + "/acknowledge"), helper, null, 200);
        assertThat(acknowledged.path("acknowledgedBy").asText()).isEqualTo(helper.id());
        assertThat(acknowledged.path("acknowledgedAt").isNull()).isFalse();
        assertThat(call(post(base + "/" + id + "/acknowledge"), owner, null, 200).path("acknowledgedBy").asText()).isEqualTo(helper.id());
        assertThat(call(get(base + "?status=OPEN"), owner, null, 200).path("totalElements").asInt()).isZero();
        assertThat(call(get(base + "?status=ACKNOWLEDGED"), owner, null, 200).path("totalElements").asInt()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM care_notifications", Integer.class)).isEqualTo(4);
        call(get(base + "/" + id), stranger, null, 404);
        call(post(base + "/" + id + "/acknowledge"), stranger, null, 404);
        call(get(base), stranger, null, 404);
        call(post(base), stranger, Map.of("message", "Bad"), 404);
        call(post(base), owner, Map.of("message", " "), 400);
        call(post(base), owner, Map.of("message", "x".repeat(1001)), 400);
        call(get(base + "?status=INVALID"), owner, null, 400);
        call(get("/api/v1/notifications?size=101"), owner, null, 400);
        assertThat(call(get("/api/v1/notifications"), stranger, null, 200).path("items").isEmpty()).isTrue();
    }

    @Test
    void shiftsSupportAssignmentFilteringUpdatesAndRejectOverlapsAndNonMembers() throws Exception {
        Account owner = account("owner@example.com");
        Account helper = account("helper@example.com");
        Account stranger = account("stranger@example.com");
        String profile = profile(owner);
        share(owner, profile, "helper@example.com");
        String base = base(profile) + "/shifts";
        Map<String, Object> first = shift(helper, "2026-01-01T00:00:00Z", "2026-01-01T08:00:00Z");
        String id = call(post(base), owner, first, 201).path("id").asText();
        call(post(base), owner, shift(owner, "2026-01-01T08:00:00Z", "2026-01-01T16:00:00Z"), 201);
        call(post(base), owner, shift(owner, "2026-01-01T07:00:00Z", "2026-01-01T09:00:00Z"), 409);
        call(post(base), owner, shift(stranger, "2026-01-02T00:00:00Z", "2026-01-02T08:00:00Z"), 400);
        call(post(base), owner, shift(owner, "2026-01-02T08:00:00Z", "2026-01-02T00:00:00Z"), 400);
        call(post(base), helper, first, 404);
        call(put(base + "/" + id), helper, first, 404);
        call(delete(base + "/" + id), helper, null, 404);
        call(get(base), stranger, null, 404);
        assertThat(call(get(base).param("assigneeId", helper.id()), helper, null, 200).path("totalElements").asInt()).isEqualTo(1);
        assertThat(call(get(base).param("from", "2026-01-01T08:00:00Z").param("to", "2026-01-01T09:00:00Z"), helper, null, 200)
                .path("totalElements").asInt()).isEqualTo(1);
        assertThat(call(get(base).param("size", "1"), helper, null, 200).path("totalPages").asInt()).isEqualTo(2);
        Map<String, Object> changed = shift(owner, "2026-01-01T01:00:00Z", "2026-01-01T07:00:00Z");
        assertThat(call(put(base + "/" + id), owner, changed, 200).path("assigneeId").asText()).isEqualTo(owner.id());
        call(delete(base + "/" + id), owner, null, 204);
        call(get(base + "/" + id), helper, null, 404);
        call(get(base + "?page=-1"), owner, null, 400);
        call(get(base + "?from=2026-02-01T00:00:00Z&to=2026-01-01T00:00:00Z"), owner, null, 400);
    }

    @Test
    void handoverRequiresAssignedPeoplePreservesNotesAndPreventsScheduleChanges() throws Exception {
        Account owner = account("owner@example.com");
        Account helper = account("helper@example.com");
        Account stranger = account("stranger@example.com");
        String profile = profile(owner);
        share(owner, profile, "helper@example.com");
        String base = base(profile) + "/shifts";
        Map<String, Object> sourceBody = shift(owner, "2026-01-01T00:00:00Z", "2026-01-01T08:00:00Z");
        String sourceId = call(post(base), owner, sourceBody, 201).path("id").asText();
        Map<String, Object> targetBody = shift(helper, "2026-01-01T08:00:00Z", "2026-01-01T16:00:00Z");
        String targetId = call(post(base), owner, targetBody, 201).path("id").asText();
        Map<String, Object> handover = Map.of("targetShiftId", targetId, "completedNotes", "Da cho an", "pendingNotes", "Can di bo");
        String handoverUrl = base + "/" + sourceId + "/handover";
        call(post(handoverUrl), helper, handover, 403);
        call(post(handoverUrl), stranger, handover, 404);
        call(post(handoverUrl), owner, Map.of("targetShiftId", sourceId, "completedNotes", "Invalid"), 400);
        call(post(handoverUrl), owner, Map.of("targetShiftId", targetId, "completedNotes", " "), 400);
        JsonNode submitted = call(post(handoverUrl), owner, handover, 201);
        assertThat(submitted.path("status").asText()).isEqualTo("SUBMITTED");
        assertThat(submitted.path("pendingNotes").asText()).isEqualTo("Can di bo");
        call(post(handoverUrl), owner, handover, 409);
        call(put(base + "/" + sourceId), owner, sourceBody, 409);
        call(put(base + "/" + targetId), owner, targetBody, 409);
        call(delete(base + "/" + sourceId), owner, null, 409);
        call(delete(base + "/" + targetId), owner, null, 409);
        call(delete(base(profile) + "/caregivers/" + helper.id()), owner, null, 409);
        call(post(handoverUrl + "/accept"), owner, null, 403);
        JsonNode accepted = call(post(handoverUrl + "/accept"), helper, null, 200);
        assertThat(accepted.path("status").asText()).isEqualTo("ACCEPTED");
        assertThat(accepted.path("acceptedBy").asText()).isEqualTo(helper.id());
        assertThat(call(post(handoverUrl + "/accept"), helper, null, 200).path("acceptedAt")).isEqualTo(accepted.path("acceptedAt"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM care_notifications WHERE kind = 'HANDOVER_ACCEPTED'", Integer.class)).isEqualTo(1);
        assertThat(call(get(handoverUrl), helper, null, 200).path("completedNotes").asText()).isEqualTo("Da cho an");
        call(delete(base(profile) + "/caregivers/" + helper.id()), owner, null, 204);
        call(get(handoverUrl), helper, null, 404);
    }

    @Test
    void handoverRejectsTargetsFromOtherProfilesAndEarlierShifts() throws Exception {
        Account owner = account("owner@example.com");
        String profile = profile(owner);
        String base = base(profile) + "/shifts";
        String earlier = call(post(base), owner, shift(owner, "2026-01-01T00:00:00Z", "2026-01-01T08:00:00Z"), 201).path("id").asText();
        String later = call(post(base), owner, shift(owner, "2026-01-01T08:00:00Z", "2026-01-01T16:00:00Z"), 201).path("id").asText();
        String other = call(post(base(profile(owner)) + "/shifts"), owner,
                shift(owner, "2026-01-02T00:00:00Z", "2026-01-02T08:00:00Z"), 201).path("id").asText();
        call(post(base + "/" + later + "/handover"), owner, Map.of("targetShiftId", earlier, "completedNotes", "Bad time"), 400);
        call(post(base + "/" + later + "/handover"), owner, Map.of("targetShiftId", other, "completedNotes", "Wrong profile"), 404);
        call(get(base + "/" + earlier + "/handover"), owner, null, 404);
    }

    @Test
    void cannotRevokeCaregiverWithUpcomingShiftUntilReassigned() throws Exception {
        Account owner = account("owner@example.com");
        Account helper = account("helper@example.com");
        String profile = profile(owner);
        share(owner, profile, "helper@example.com");
        String base = base(profile);
        String id = call(post(base + "/shifts"), owner, shift(helper, "2999-01-01T00:00:00Z", "2999-01-01T08:00:00Z"), 201).path("id").asText();
        call(delete(base + "/caregivers/" + helper.id()), owner, null, 409);
        call(put(base + "/shifts/" + id), owner, shift(owner, "2999-01-01T00:00:00Z", "2999-01-01T08:00:00Z"), 200);
        call(delete(base + "/caregivers/" + helper.id()), owner, null, 204);
        call(get(base + "/shifts"), helper, null, 404);
    }

    @Test
    void profileDeletionCascadesAllCareDataButPreservesOtherProfile() throws Exception {
        Account owner = account("owner@example.com");
        Account helper = account("helper@example.com");
        String profile = profile(owner);
        String otherProfile = profile(owner);
        share(owner, profile, "helper@example.com");
        call(post(base(profile) + "/diary-entries"), helper, diary("OTHER", "2026-01-01T00:00:00Z", "Delete me"), 201);
        call(post(base(otherProfile) + "/diary-entries"), owner, diary("OTHER", "2026-01-01T00:00:00Z", "Keep me"), 201);
        call(post(base(profile) + "/sos-requests"), owner, Map.of("message", "Help"), 201);
        String source = call(post(base(profile) + "/shifts"), owner, shift(owner, "2026-01-01T00:00:00Z", "2026-01-01T08:00:00Z"), 201).path("id").asText();
        String target = call(post(base(profile) + "/shifts"), owner, shift(helper, "2026-01-01T08:00:00Z", "2026-01-01T16:00:00Z"), 201).path("id").asText();
        call(post(base(profile) + "/shifts/" + source + "/handover"), owner,
                Map.of("targetShiftId", target, "completedNotes", "Done"), 201);
        call(delete(base(profile)), owner, null, 204);
        for (String table : List.of("care_shifts", "care_handovers", "sos_requests", "profile_caregivers", "care_notifications"))
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM care_diary_entries", Integer.class)).isEqualTo(1);
        assertThat(call(get(base(otherProfile) + "/diary-entries"), owner, null, 200).path("items").get(0).path("content").asText()).isEqualTo("Keep me");
    }

    @Test
    void simultaneousShiftCreationCannotDoubleBookProfile() throws Exception {
        Account owner = account("owner@example.com");
        String profile = profile(owner);
        String base = base(profile) + "/shifts";
        String body = json.writeValueAsString(shift(owner, "2026-01-01T00:00:00Z", "2026-01-01T08:00:00Z"));
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Callable<Integer> create = () -> {
                start.await();
                return mvc.perform(post(base).header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON).content(body)).andReturn().getResponse().getStatus();
            };
            Future<Integer> first = executor.submit(create);
            Future<Integer> second = executor.submit(create);
            start.countDown();
            assertThat(List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS))).containsExactlyInAnyOrder(201, 409);
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM care_shifts", Integer.class)).isEqualTo(1);
    }

    @Test
    void institutionalModeExposesShiftsAndHandoversInOpenApi() throws Exception {
        JsonNode spec = call(get("/v3/api-docs"), null, null, 200);
        JsonNode paths = spec.path("paths");
        String base = "/api/v1/profiles/{profileId}/shifts";
        assertThat(paths.path(base).has("get")).isTrue();
        assertThat(paths.path(base).has("post")).isTrue();
        for (String method : List.of("get", "put", "delete"))
            assertThat(paths.path(base + "/{id}").has(method)).isTrue();
        assertThat(paths.path(base + "/{id}/handover").has("get")).isTrue();
        assertThat(paths.path(base + "/{id}/handover").has("post")).isTrue();
        assertThat(paths.path(base + "/{id}/handover/accept").has("post")).isTrue();
        assertThat(spec.path("info").path("description").asText()).contains("Đang bật phần mở rộng");
    }

    @Test
    void institutionalModeKeepsAllNotificationKindsVisibleAndPrivate() throws Exception {
        Account owner = account("institution.owner@example.com");
        Account stranger = account("institution.stranger@example.com");
        String profile = profile(owner);
        for (CareNotification.Kind kind : List.of(CareNotification.Kind.SOS_REQUESTED,CareNotification.Kind.SOS_ACKNOWLEDGED,CareNotification.Kind.SHIFT_ASSIGNED,CareNotification.Kind.HANDOVER_SUBMITTED,CareNotification.Kind.HANDOVER_ACCEPTED))
            notifications.send(UUID.fromString(profile), List.of(UUID.fromString(owner.id())), kind, UUID.randomUUID());
        notifications.send(UUID.fromString(profile), List.of(UUID.fromString(stranger.id())),
                CareNotification.Kind.SHIFT_ASSIGNED, UUID.randomUUID());

        JsonNode history = call(get("/api/v1/notifications"), owner, null, 200);
        assertThat(history.path("totalElements").asInt()).isEqualTo(5);
        Set<String> kinds = new HashSet<>();
        history.path("items").forEach(item -> kinds.add(item.path("kind").asText()));
        assertThat(kinds).containsExactlyInAnyOrder("SOS_REQUESTED", "SOS_ACKNOWLEDGED", "SHIFT_ASSIGNED",
                "HANDOVER_SUBMITTED", "HANDOVER_ACCEPTED");
        String id = history.path("items").get(0).path("id").asText();
        call(put("/api/v1/notifications/" + id + "/read"), owner, null, 200);
        assertThat(call(get("/api/v1/notifications?unreadOnly=true&size=1"), owner, null, 200)
                .path("totalElements").asInt()).isEqualTo(4);
        assertThat(call(get("/api/v1/notifications"), stranger, null, 200)
                .path("totalElements").asInt()).isEqualTo(1);
    }

    private Account account(String email) throws Exception {
        call(post("/api/v1/auth/register"), null, Map.of("fullName", "Test User", "email", email, "password", "Password123!"), 201);
        return login(email);
    }

    private Account login(String email) throws Exception {
        JsonNode response = call(post("/api/v1/auth/login"), null, Map.of("email", email, "password", "Password123!"), 200);
        return new Account(response.path("accessToken").asText(), response.path("user").path("id").asText());
    }

    private String profile(Account owner) throws Exception {
        return call(post("/api/v1/profiles"), owner, profileBody(), 201).path("id").asText();
    }

    private Map<String, Object> profileBody() {
        return Map.of("fullName", "Nguyen Van A", "dateOfBirth", "1955-01-01", "ageGroup", "ELDERLY", "gender", "MALE");
    }

    private String base(String profileId) { return "/api/v1/profiles/" + profileId; }

    private void share(Account owner, String profile, String email) throws Exception {
        call(post(base(profile) + "/caregivers"), owner, Map.of("email", email), 201);
    }

    private Map<String, Object> diary(String category, String occurredAt, String content) {
        return Map.of("category", category, "occurredAt", occurredAt, "content", content);
    }

    private Map<String, Object> shift(Account assignee, String startsAt, String endsAt) {
        return Map.of("assigneeId", assignee.id(), "startsAt", startsAt, "endsAt", endsAt, "notes", "Theo doi va ghi nhat ky");
    }

    private JsonNode call(MockHttpServletRequestBuilder request, Account account, Object body, int expected) throws Exception {
        if (account != null) request.header("Authorization", "Bearer " + account.token());
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        MvcResult result = mvc.perform(request).andExpect(status().is(expected)).andReturn();
        String response = result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        return response.isEmpty() ? json.nullNode() : json.readTree(response);
    }
}
