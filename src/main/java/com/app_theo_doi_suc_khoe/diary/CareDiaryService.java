package com.app_theo_doi_suc_khoe.diary;

import com.app_theo_doi_suc_khoe.common.ApiException;
import com.app_theo_doi_suc_khoe.common.HistoryPage;
import com.app_theo_doi_suc_khoe.sharing.ProfileAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import static com.app_theo_doi_suc_khoe.diary.CareDiaryDtos.*;
import static com.app_theo_doi_suc_khoe.diary.CareDiaryEntry.Category;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CareDiaryService {
    private final CareDiaryRepository entries;
    private final ProfileAccessService profiles;

    public HistoryPage<EntryResponse> list(UUID ownerId, UUID profileId, Category category, Instant from, Instant to,
                                int page, int size) {
        profiles.requireAccessible(ownerId, profileId);
        if (from != null && to != null && from.isAfter(to))
            throw ApiException.badRequest("Thời điểm bắt đầu phải trước hoặc bằng thời điểm kết thúc.");
        Specification<CareDiaryEntry> filter = (root, query, cb) -> cb.equal(root.get("profileId"), profileId);
        if (category != null) filter = filter.and((root, query, cb) -> cb.equal(root.get("category"), category));
        if (from != null) filter = filter.and((root, query, cb) -> cb.greaterThanOrEqualTo(root.get("occurredAt"), from));
        if (to != null) filter = filter.and((root, query, cb) -> cb.lessThanOrEqualTo(root.get("occurredAt"), to));
        return HistoryPage.from(entries.findAll(filter, HistoryPage.request(page, size, "occurredAt", "createdAt", "id")),
                EntryResponse::from);
    }

    public EntryResponse get(UUID ownerId, UUID profileId, UUID entryId) {
        profiles.requireAccessible(ownerId, profileId);
        return EntryResponse.from(requireEntry(profileId, entryId));
    }

    @Transactional
    public EntryResponse create(UUID ownerId, UUID profileId, EntryRequest request) {
        profiles.lockAccessible(ownerId, profileId);
        CareDiaryEntry entry = new CareDiaryEntry();
        entry.setProfileId(profileId);
        entry.setRecordedBy(ownerId);
        entry.setUpdatedBy(ownerId);
        apply(entry, request);
        return EntryResponse.from(entries.saveAndFlush(entry));
    }

    @Transactional
    public EntryResponse update(UUID ownerId, UUID profileId, UUID entryId, EntryRequest request) {
        profiles.lockAccessible(ownerId, profileId);
        CareDiaryEntry entry = requireEntry(profileId, entryId);
        entry.setUpdatedBy(ownerId);
        apply(entry, request);
        return EntryResponse.from(entries.saveAndFlush(entry));
    }

    @Transactional
    public void delete(UUID ownerId, UUID profileId, UUID entryId) {
        profiles.lockAccessible(ownerId, profileId);
        entries.delete(requireEntry(profileId, entryId));
    }

    private CareDiaryEntry requireEntry(UUID profileId, UUID entryId) {
        return entries.findByIdAndProfileId(entryId, profileId).orElseThrow(ApiException::notFound);
    }

    private void apply(CareDiaryEntry entry, EntryRequest request) {
        entry.setCategory(request.category());
        entry.setOccurredAt(request.occurredAt().truncatedTo(ChronoUnit.MICROS));
        entry.setContent(request.content().strip());
    }
public DailySummary dailySummary(UUID user,UUID profile,java.time.LocalDate date,String zoneId) {
 profiles.requireAccessible(user,profile);java.time.ZoneId zone;try{zone=java.time.ZoneId.of(zoneId);}catch(java.time.DateTimeException e){throw ApiException.badRequest("Invalid time zone.");}
 Instant from=date.atStartOfDay(zone).toInstant(),to=date.plusDays(1).atStartOfDay(zone).toInstant();
 Specification<CareDiaryEntry> f=(r,q,b)->b.and(b.equal(r.get("profileId"),profile),b.greaterThanOrEqualTo(r.get("occurredAt"),from),b.lessThan(r.get("occurredAt"),to));
 var rows=entries.findAll(f,org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC,"occurredAt","createdAt","id"));
 var grouped=new java.util.EnumMap<Category,java.util.List<EntryResponse>>(Category.class);for(var c:Category.values())grouped.put(c,new java.util.ArrayList<>());var authors=new java.util.HashSet<UUID>();
 for(var e:rows){grouped.get(e.getCategory()).add(EntryResponse.from(e));authors.add(e.getRecordedBy());}
 return new DailySummary(date,zoneId,!rows.isEmpty(),rows.size(),grouped,authors);
 }
}
