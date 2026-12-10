package com.app_theo_doi_suc_khoe.diary;

import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;
import static com.app_theo_doi_suc_khoe.diary.CareDiaryEntry.Category;

public final class CareDiaryDtos {
    private CareDiaryDtos() { }

    public record EntryRequest(
            @NotNull Category category,
            @NotNull @PastOrPresent Instant occurredAt,
            @NotBlank @Size(max = 2000) String content) { }

    public record EntryResponse(UUID id, UUID profileId, UUID recordedBy, UUID updatedBy, Category category, Instant occurredAt,
                                String content, Instant createdAt, Instant updatedAt) {
        static EntryResponse from(CareDiaryEntry entry) {
            return new EntryResponse(entry.getId(), entry.getProfileId(), entry.getRecordedBy(), entry.getUpdatedBy(), entry.getCategory(),
                    entry.getOccurredAt(), entry.getContent(), entry.getCreatedAt(), entry.getUpdatedAt());
        }
    }

public record DailySummary(java.time.LocalDate date,String zoneId,boolean hasData,int totalEntries,java.util.Map<Category,java.util.List<EntryResponse>> entries,java.util.Set<UUID> recordedBy) { }
}
