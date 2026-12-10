package com.app_theo_doi_suc_khoe.monitor;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class MonitorDtos {
    private MonitorDtos() {}

    public enum Kind { FALL, IMMOBILITY }

    public record Sample(@DecimalMin("-600") @DecimalMax("60") double seconds,
                         @DecimalMin("0") @DecimalMax("100") double hipPercent,
                         @DecimalMin("0") @DecimalMax("90") double torsoDegrees,
                         @DecimalMin("0") @DecimalMax("1000") double motion) {}

    public record Evidence(@NotNull @Size(min=1, max=160) List<@NotNull @Valid Sample> samples,
                           @DecimalMin("0") @DecimalMax("100") double hipDropTorso,
                           @DecimalMin("0") @DecimalMax("600") double lowSeconds,
                           @DecimalMin("0") @DecimalMax("600") double stillSeconds) {}

    public record Detection(@NotNull UUID eventId, @NotNull UUID trackId, @NotNull Kind kind,
                            @NotNull @PastOrPresent Instant occurredAt, UUID profileId,
                            UUID previousEventId, @NotNull @Valid Evidence evidence, Boolean historyOnly) {}
    public record EventReceipt(UUID alertId, boolean duplicate) {}
    public record Link(@NotNull UUID profileId) {}
    public record CheckResult(@NotBlank @Size(max=1000) String result) {}
    public record Settings(@NotNull Boolean enabled) {}
    public record Call(UUID id, int attempt, String status, Instant confirmedAt, String provider, String providerState,
                       String contactName, Instant queuedAt, Instant submittedAt, Instant finishedAt) {}
    public record Alert(UUID id, UUID cameraId, String cameraName, Kind kind, Instant occurredAt, Instant continuedAt,
                        Evidence evidence, Evidence continuationEvidence, UUID profileId, String profileName,
                        UUID incidentId, String status, Instant acknowledgedAt, List<Call> calls,
                        boolean mayAcknowledge, boolean mayLink, String voiceState, Instant checkedAt,
                        String checkResult, boolean mayCheck) {}
}

