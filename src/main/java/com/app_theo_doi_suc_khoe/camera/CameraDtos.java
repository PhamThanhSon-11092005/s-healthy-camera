package com.app_theo_doi_suc_khoe.camera;

import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.UUID;

public final class CameraDtos {
    private CameraDtos() { }

    public record CameraRequest(
            UUID profileId,
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Size(max = 2048) String streamUrl,
            @Size(max = 128) String username,
            @Size(max = 256) String password,
            @NotNull Boolean enabled) {
        @Override public String toString() { return "CameraRequest[redacted]"; }
    }

    public record CameraResponse(UUID id, UUID ownerAccountId, UUID profileId, String name,
                                 String sourceType, boolean credentialsConfigured, boolean enabled,
                                 Camera.Status status, Instant createdAt, Instant updatedAt) {
        static CameraResponse from(Camera camera) {
            return new CameraResponse(camera.getId(), camera.getOwnerId(), camera.getProfileId(), camera.getName(),
                    "RTSP", camera.getUsernameEncrypted() != null, camera.isEnabled(), camera.getStatus(),
                    camera.getCreatedAt(), camera.getUpdatedAt());
        }
    }
}
