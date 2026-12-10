package com.app_theo_doi_suc_khoe.incident;
import jakarta.validation.constraints.*;import java.time.*;import java.util.*;import static com.app_theo_doi_suc_khoe.incident.CareIncident.*;
public final class IncidentDtos {
 @io.swagger.v3.oas.annotations.media.Schema(name="IncidentRequest")
 public record Request(@NotBlank @Size(max=160) String title,@NotNull Type type,@NotBlank @Size(max=4000) String description,
 @NotNull @PastOrPresent Instant occurredAt,@Size(max=300) String location,@NotNull Boolean important,@Size(max=2000) String notes,UUID sosId,UUID requestId,Source source){@Override public String toString(){return "IncidentRequest[redacted]";}}
 public record StatusRequest(@NotNull Status status,@Size(max=4000) String result,@Size(max=2000) String notes){@Override public String toString(){return "IncidentStatusRequest[redacted]";}}
 @io.swagger.v3.oas.annotations.media.Schema(name="IncidentResponse")
 public record Response(UUID id,UUID profileId,String title,Type type,String description,Instant occurredAt,String location,Source source,Status status,boolean important,UUID recordedBy,UUID acknowledgedBy,Instant acknowledgedAt,String result,String notes,UUID sosId,Instant createdAt,Instant updatedAt){static Response from(CareIncident e){return new Response(e.getId(),e.getProfileId(),e.getTitle(),e.getType(),e.getDescription(),e.getOccurredAt(),e.getLocation(),e.getSource(),e.getStatus(),e.isImportant(),e.getRecordedBy(),e.getAcknowledgedBy(),e.getAcknowledgedAt(),e.getResult(),e.getNotes(),e.getSosId(),e.getCreatedAt(),e.getUpdatedAt());}}
 public record EventResponse(UUID id,UUID actorId,String fromStatus,String toStatus,String notes,Instant createdAt){static EventResponse from(IncidentEvent e){return new EventResponse(e.getId(),e.getActorId(),e.getFromStatus(),e.getToStatus(),e.getNotes(),e.getCreatedAt());}}
 public record EvidenceRequest(@NotNull UUID documentId){}
 public record EvidenceResponse(UUID documentId,Instant linkedAt){}
}
