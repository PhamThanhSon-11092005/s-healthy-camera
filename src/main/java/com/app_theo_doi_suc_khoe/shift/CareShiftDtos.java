package com.app_theo_doi_suc_khoe.shift;

import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.UUID;

public final class CareShiftDtos {
    private CareShiftDtos() { }

    public record ShiftRequest(@NotNull UUID assigneeId, @NotNull Instant startsAt,
                               @NotNull Instant endsAt, @Size(max = 2000) String notes) { }

    public record ShiftResponse(UUID id, UUID profileId, UUID assigneeId, Instant startsAt, Instant endsAt,
                                String notes, Instant createdAt, Instant updatedAt, Boolean handoverLocked) {
        static ShiftResponse from(CareShift s) {
            return from(s, null);
        }

        static ShiftResponse from(CareShift s, Boolean handoverLocked) {
            return new ShiftResponse(s.getId(), s.getProfileId(), s.getAssigneeId(), s.getStartsAt(), s.getEndsAt(),
                    s.getNotes(), s.getCreatedAt(), s.getUpdatedAt(), handoverLocked);
        }
    }

    public record HandoverRequest(@NotNull UUID targetShiftId, @NotBlank @Size(max = 2000) String completedNotes,
                                  @Size(max = 2000) String pendingNotes) { }

    public record HandoverResponse(UUID id, UUID profileId, UUID sourceShiftId, UUID targetShiftId, UUID submittedBy,
                                   String completedNotes, String pendingNotes, String status, UUID acceptedBy,
                                   Instant acceptedAt, Instant createdAt, Instant updatedAt) {
        static HandoverResponse from(CareHandover h) {
            return new HandoverResponse(h.getId(), h.getProfileId(), h.getSourceShiftId(), h.getTargetShiftId(),
                    h.getSubmittedBy(), h.getCompletedNotes(), h.getPendingNotes(),
                    h.getAcceptedAt() == null ? "SUBMITTED" : "ACCEPTED", h.getAcceptedBy(), h.getAcceptedAt(),
                    h.getCreatedAt(), h.getUpdatedAt());
        }
    }
}
