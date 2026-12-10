package com.app_theo_doi_suc_khoe.integration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OpenApiIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Test
    void healthModulesHaveDistinctSchemasAndPrivateFileContracts() throws Exception {
        String body = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode spec = json.readTree(body), schemas = spec.path("components").path("schemas");
        assertThat(schemas.path("HealthMeasurementRequest").path("properties").has("measuredAt")).isTrue();
        assertThat(schemas.path("HealthMeasurementRequest").path("properties").has("title")).isFalse();
        assertThat(schemas.path("IncidentRequest").path("properties").has("title")).isTrue();
        assertThat(schemas.path("IncidentRequest").path("properties").has("measuredAt")).isFalse();
        assertThat(schemas.path("DocumentResponse").path("properties").has("storageKey")).isFalse();
        JsonNode paths = spec.path("paths");
        for (String path : new String[]{"/api/v1/profiles/{profileId}/medical/documents",
                "/api/v1/profiles/{profileId}/health-measurements/chart",
                "/api/v1/profiles/{profileId}/diary-entries/daily-summary",
                "/api/v1/profiles/{profileId}/incidents/{id}/status",
                "/api/v1/profiles/{profileId}/medication-reminders/today",
                "/api/v1/profiles/{profileId}/appointments/upcoming"})
            assertThat(paths.has(path)).as(path).isTrue();
    }

    @Test
    void publicSpecificationDescribesBearerAuthAndKeepsRegistrationAndLoginPublic() throws Exception {
        String body = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode spec = json.readTree(body);
        assertThat(spec.path("info").path("title").asText()).isEqualTo("S-Healthy API");
        JsonNode scheme = spec.path("components").path("securitySchemes").path("bearerAuth");
        assertThat(scheme.path("type").asText()).isEqualTo("http");
        assertThat(scheme.path("scheme").asText()).isEqualTo("bearer");
        assertThat(scheme.path("bearerFormat").asText()).isEqualTo("opaque");
        assertThat(spec.path("security").get(0).has("bearerAuth")).isTrue();
        JsonNode paths = spec.path("paths");
        for (String path : new String[]{"/api/v1/auth/register", "/api/v1/auth/login"}) {
            JsonNode security = paths.path(path).path("post").path("security");
            assertThat(security.isArray()).isTrue();
            assertThat(security.isEmpty()).isTrue();
        }
        for (String path : new String[]{"/api/v1/auth/me", "/api/v1/profiles", "/api/v1/cameras",
                "/api/v1/notifications", "/api/v1/profiles/{profileId}/caregivers",
                "/api/v1/profiles/{profileId}/diary-entries", "/api/v1/profiles/{profileId}/sos-requests"})
            assertThat(paths.has(path)).as(path).isTrue();
        assertThat(paths.toString()).doesNotContain("/shifts", "/handover");
        assertThat(spec.path("info").path("description").asText())
                .contains("gia đình", "người thân lớn tuổi", "phân ca và bàn giao đang tắt");
        assertThat(paths.path("/api/v1/profiles/{profileId}/caregivers").path("get").path("tags").get(0).asText())
                .isEqualTo("Chia sẻ cho người thân");
        assertThat(paths.path("/api/v1/profiles/{profileId}/diary-entries").path("get").path("tags").get(0).asText())
                .isEqualTo("Nhật ký gia đình");
        assertThat(paths.has("/error")).isFalse();
        assertThat(body).doesNotContain("AccountPrincipal", "tokenHash", "petstore.swagger.io");
        assertThat(paths.path("/api/v1/auth/me").path("get").path("parameters").isMissingNode()).isTrue();
        assertThat(paths.path("/api/v1/auth/me").path("get").path("tags").get(0).asText()).isEqualTo("Tài khoản");
    }

    @Test
    void swaggerUiAssetsAndConfigCanLoadWithoutAuthentication() throws Exception {
        mvc.perform(get("/swagger-ui.html")).andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/swagger-ui/index.html"));
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Swagger UI")));
        mvc.perform(get("/swagger-ui/swagger-ui-bundle.js")).andExpect(status().isOk());
        mvc.perform(get("/swagger-ui/swagger-ui.css")).andExpect(status().isOk());
        mvc.perform(get("/swagger-ui/swagger-initializer.js")).andExpect(status().isOk())
                .andExpect(content().string(containsString("/v3/api-docs/swagger-config")));
        mvc.perform(get("/v3/api-docs/swagger-config")).andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value("/v3/api-docs"));
        mvc.perform(get("/v3/api-docs.yaml")).andExpect(status().isOk());
    }

    @Test
    void permittingDocumentationDoesNotPermitBusinessApiOrOtherMethods() throws Exception {
        for (String path : new String[]{"/api/v1/auth/me", "/api/v1/profiles", "/api/v1/cameras",
                "/api/v1/notifications", "/api/v1/profiles/" + UUID.randomUUID() + "/diary-entries"})
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/profiles").header("Authorization", "Bearer invalid-token"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/v3/api-docs")).andExpect(status().isUnauthorized());
    }
}
