package com.app_theo_doi_suc_khoe.sos;

import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.UUID;

public final class SosDtos {
    private SosDtos() { }

    public record SosRequestBody(@NotBlank @Size(max = 1000) String message) { }

    public record SosResponse(UUID id, UUID profileId, UUID requestedBy, String message, SosRequest.Status status,
                              UUID acknowledgedBy, Instant acknowledgedAt, Instant createdAt, Instant updatedAt) {
        static SosResponse from(SosRequest request) {
            return new SosResponse(request.getId(), request.getProfileId(), request.getRequestedBy(), request.getMessage(),
                    request.getStatus(), request.getAcknowledgedBy(), request.getAcknowledgedAt(), request.getCreatedAt(), request.getUpdatedAt());
        }
    }
}
