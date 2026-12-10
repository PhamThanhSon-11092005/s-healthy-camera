package com.app_theo_doi_suc_khoe.diary;

import io.swagger.v3.oas.annotations.tags.Tag;

import com.app_theo_doi_suc_khoe.auth.AccountPrincipal;
import com.app_theo_doi_suc_khoe.common.HistoryPage;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.time.Instant;
import java.util.UUID;
import static com.app_theo_doi_suc_khoe.diary.CareDiaryDtos.*;
import static com.app_theo_doi_suc_khoe.diary.CareDiaryEntry.Category;

@RestController
@Tag(name = "Nhật ký gia đình", description = "Ghi sinh hoạt, giấc ngủ và tình trạng; có tổng hợp theo ngày, sự cố được quản lý ở nhóm API riêng.")
@RequestMapping("/api/v1/profiles/{profileId}/diary-entries")
@RequiredArgsConstructor
public class CareDiaryController {
    private final CareDiaryService service;

    @GetMapping
    HistoryPage<EntryResponse> list(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID profileId,
            @RequestParam(required = false) Category category,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return service.list(user.userId(), profileId, category, from, to, page, size);
    }

    @PostMapping
    ResponseEntity<EntryResponse> create(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID profileId,
                                         @Valid @RequestBody EntryRequest request) {
        EntryResponse result = service.create(user.userId(), profileId, request);
        return ResponseEntity.created(URI.create("/api/v1/profiles/" + profileId + "/diary-entries/" + result.id())).body(result);
    }

    @GetMapping("/{entryId}")
    EntryResponse get(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID profileId, @PathVariable UUID entryId) {
        return service.get(user.userId(), profileId, entryId);
    }

    @PutMapping("/{entryId}")
    EntryResponse update(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID profileId,
                         @PathVariable UUID entryId, @Valid @RequestBody EntryRequest request) {
        return service.update(user.userId(), profileId, entryId, request);
    }

    @DeleteMapping("/{entryId}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID profileId, @PathVariable UUID entryId) {
        service.delete(user.userId(), profileId, entryId);
    }
@GetMapping("/daily-summary")
 CareDiaryDtos.DailySummary daily(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID profileId,@RequestParam java.time.LocalDate date,@RequestParam(defaultValue="Asia/Ho_Chi_Minh") String zoneId){return service.dailySummary(u.userId(),profileId,date,zoneId);}
}
