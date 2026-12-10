package com.app_theo_doi_suc_khoe.integration;

import com.app_theo_doi_suc_khoe.config.CareFeatures;
import com.app_theo_doi_suc_khoe.notification.CareNotification;
import com.app_theo_doi_suc_khoe.notification.CareNotificationService;
import com.app_theo_doi_suc_khoe.shift.*;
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
import java.time.Instant;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class FamilyModeIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired CareFeatures features;
    @Autowired CareShiftRepository shifts;
    @Autowired CareHandoverRepository handovers;
    @Autowired CareNotificationService notifications;

    private record Account(String token, UUID id) { }

    @BeforeEach
    void resetDatabase() {
        for (String table : List.of("care_notifications", "care_handovers", "care_shifts", "sos_requests", "profile_caregivers",
                "care_diary_entries", "cameras", "emergency_contacts", "monitoring_addresses", "care_profiles", "auth_sessions", "users"))
            jdbc.update("DELETE FROM " + table);
    }

    @Test
    void defaultFamilyModeDoesNotExposeAnyShiftOrHandoverOperation() throws Exception {
        assertThat(features.institutionalCareEnabled()).isFalse();
        Account owner = account("owner@example.com");
        UUID profile = profile(owner);
        String base = base(profile) + "/shifts";
        String detail = base + "/" + UUID.randomUUID();
        for (MockHttpServletRequestBuilder request : List.of(get(base), post(base), get(detail), put(detail), delete(detail),
                get(detail + "/handover"), post(detail + "/handover"), post(detail + "/handover/accept")))
            call(request, owner, null, 404);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM care_shifts", Integer.class)).isZero();
    }

    @Test
    void familyJourneySupportsSharingDiaryAndSosWithoutShifts() throws Exception {
        Account owner = account("owner@example.com");
        Account relative = account("relative@example.com");
        UUID profile = profile(owner);
        share(owner, profile, "relative@example.com");
        JsonNode diary = call(post(base(profile) + "/diary-entries"), relative,
                Map.of("category", "OTHER", "occurredAt", "2026-01-01T12:00:00Z",
                        "content", "Sinh hoat binh thuong, ngu trua mot gio."), 201);
        assertThat(diary.path("recordedBy").asText()).isEqualTo(relative.id().toString());
        JsonNode sos = call(post(base(profile) + "/sos-requests"), owner, Map.of("message", "Can nguoi than kiem tra"), 201);
        JsonNode inbox = call(get("/api/v1/notifications?unreadOnly=true"), relative, null, 200);
        assertThat(inbox.path("totalElements").asInt()).isEqualTo(1);
        String id = inbox.path("items").get(0).path("id").asText();
        call(put("/api/v1/notifications/" + id + "/read"), relative, null, 200);
        String sosPath = base(profile) + "/sos-requests/" + sos.path("id").asText();
        assertThat(call(get(sosPath), owner, null, 200).path("status").asText()).isEqualTo("OPEN");
        JsonNode accepted = call(post(sosPath + "/acknowledge"), relative, null, 200);
        assertThat(accepted.path("acknowledgedBy").asText()).isEqualTo(relative.id().toString());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM care_shifts", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM care_handovers", Integer.class)).isZero();
    }

    @Test
    void familyCanRevokeRelativeDespiteLegacyUpcomingShiftAndPendingHandover() throws Exception {
        Account owner = account("owner@example.com");
        Account relative = account("relative@example.com");
        UUID profile = profile(owner);
        share(owner, profile, "relative@example.com");
        CareShift source = legacyShift(profile, owner.id(), "2999-01-01T00:00:00Z", "2999-01-01T08:00:00Z");
        CareShift target = legacyShift(profile, relative.id(), "2999-01-01T08:00:00Z", "2999-01-01T16:00:00Z");
        CareHandover handover = new CareHandover();
        handover.setProfileId(profile);
        handover.setSourceShiftId(source.getId());
        handover.setTargetShiftId(target.getId());
        handover.setSubmittedBy(owner.id());
        handover.setCompletedNotes("Ban giao cu dang cho");
        handovers.saveAndFlush(handover);
        assertThat(shifts.countOutstanding(profile, relative.id(), Instant.now())).isEqualTo(1);

        call(delete(base(profile) + "/caregivers/" + relative.id()), owner, null, 204);
        call(get(base(profile)), relative, null, 404);
        call(get(base(profile) + "/diary-entries"), relative, null, 404);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM care_shifts", Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM care_handovers WHERE accepted_at IS NULL", Integer.class)).isEqualTo(1);
    }

    @Test
    void familyFiltersLegacyNotificationsBeforePaginationWithoutDeletingThemOrLeakingOtherRecipients() throws Exception {
        Account owner = account("owner@example.com");
        Account stranger = account("stranger@example.com");
        UUID profile = profile(owner);
        for (CareNotification.Kind kind : List.of(CareNotification.Kind.SOS_REQUESTED,CareNotification.Kind.SOS_ACKNOWLEDGED,CareNotification.Kind.SHIFT_ASSIGNED,CareNotification.Kind.HANDOVER_SUBMITTED,CareNotification.Kind.HANDOVER_ACCEPTED))
            notifications.send(profile, List.of(owner.id()), kind, UUID.randomUUID());
        notifications.send(profile, List.of(stranger.id()), CareNotification.Kind.SOS_REQUESTED, UUID.randomUUID());

        JsonNode first = call(get("/api/v1/notifications?size=1"), owner, null, 200);
        JsonNode second = call(get("/api/v1/notifications?size=1&page=1"), owner, null, 200);
        for (JsonNode page : List.of(first, second)) {
            assertThat(page.path("totalElements").asInt()).isEqualTo(2);
            assertThat(page.path("totalPages").asInt()).isEqualTo(2);
            assertThat(page.path("items").size()).isEqualTo(1);
        }
        assertThat(Set.of(first.path("items").get(0).path("kind").asText(),
                second.path("items").get(0).path("kind").asText()))
                .containsExactlyInAnyOrder("SOS_REQUESTED", "SOS_ACKNOWLEDGED");
        String readId = first.path("items").get(0).path("id").asText();
        call(put("/api/v1/notifications/" + readId + "/read"), stranger, null, 404);
        call(put("/api/v1/notifications/" + readId + "/read"), owner, null, 200);
        JsonNode unread = call(get("/api/v1/notifications?unreadOnly=true&size=1"), owner, null, 200);
        assertThat(unread.path("totalElements").asInt()).isEqualTo(1);
        assertThat(unread.path("totalPages").asInt()).isEqualTo(1);
        assertThat(unread.path("items").get(0).path("id").asText()).isNotEqualTo(readId);
        assertThat(call(get("/api/v1/notifications?page=2&size=1"), owner, null, 200).path("items").isEmpty()).isTrue();
        assertThat(call(get("/api/v1/notifications"), stranger, null, 200).path("totalElements").asInt()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM care_notifications WHERE recipient_id = ?",
                Integer.class, owner.id())).isEqualTo(5);
    }

    private CareShift legacyShift(UUID profile, UUID assignee, String start, String end) {
        CareShift shift = new CareShift();
        shift.setProfileId(profile);
        shift.setAssigneeId(assignee);
        shift.setStartsAt(Instant.parse(start));
        shift.setEndsAt(Instant.parse(end));
        return shifts.saveAndFlush(shift);
    }

    private Account account(String email) throws Exception {
        call(post("/api/v1/auth/register"), null,
                Map.of("fullName", "Nguoi than", "email", email, "password", "Password123!"), 201);
        JsonNode response = call(post("/api/v1/auth/login"), null,
                Map.of("email", email, "password", "Password123!"), 200);
        return new Account(response.path("accessToken").asText(), UUID.fromString(response.path("user").path("id").asText()));
    }

    private UUID profile(Account owner) throws Exception {
        JsonNode response = call(post("/api/v1/profiles"), owner,
                Map.of("fullName", "Nguoi than lon tuoi", "dateOfBirth", "1955-01-01", "ageGroup", "ELDERLY", "gender", "MALE"), 201);
        return UUID.fromString(response.path("id").asText());
    }

    private String base(UUID profile) { return "/api/v1/profiles/" + profile; }

    private void share(Account owner, UUID profile, String email) throws Exception {
        call(post(base(profile) + "/caregivers"), owner, Map.of("email", email), 201);
    }

    private JsonNode call(MockHttpServletRequestBuilder request, Account account, Object body, int expected) throws Exception {
        if (account != null) request.header("Authorization", "Bearer " + account.token());
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        MvcResult result = mvc.perform(request).andExpect(status().is(expected)).andReturn();
        String response = result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        return response.isEmpty() ? json.nullNode() : json.readTree(response);
    }
}
