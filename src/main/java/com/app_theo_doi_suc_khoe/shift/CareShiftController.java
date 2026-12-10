package com.app_theo_doi_suc_khoe.shift;

import io.swagger.v3.oas.annotations.tags.Tag;

import com.app_theo_doi_suc_khoe.auth.AccountPrincipal;
import com.app_theo_doi_suc_khoe.common.HistoryPage;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.time.Instant;
import java.util.UUID;
import static com.app_theo_doi_suc_khoe.shift.CareShiftDtos.*;

@RestController
@ConditionalOnProperty(name = "app.features.institutional-care-enabled", havingValue = "true")
@Tag(name = "Phân ca và bàn giao")
@RequestMapping("/api/v1/profiles/{profileId}/shifts")
@RequiredArgsConstructor
public class CareShiftController {
    private final CareShiftService service;

    @GetMapping
    HistoryPage<ShiftResponse> list(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID profileId,
            @RequestParam(required = false) UUID assigneeId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return service.list(user.userId(), profileId, assigneeId, from, to, page, size);
    }

    @PostMapping
    ResponseEntity<ShiftResponse> create(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID profileId,
                                         @Valid @RequestBody ShiftRequest body) {
        ShiftResponse result = service.create(user.userId(), profileId, body);
        return ResponseEntity.created(URI.create("/api/v1/profiles/" + profileId + "/shifts/" + result.id())).body(result);
    }

    @GetMapping("/{id}")
    ShiftResponse get(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID profileId, @PathVariable UUID id) {
        return service.get(user.userId(), profileId, id);
    }

    @PutMapping("/{id}")
    ShiftResponse update(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID profileId, @PathVariable UUID id,
                         @Valid @RequestBody ShiftRequest body) {
        return service.update(user.userId(), profileId, id, body);
    }

    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID profileId, @PathVariable UUID id) {
        service.delete(user.userId(), profileId, id);
    }

    @GetMapping("/{id}/handover")
    HandoverResponse handover(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID profileId, @PathVariable UUID id) {
        return service.getHandover(user.userId(), profileId, id);
    }

    @PostMapping("/{id}/handover")
    ResponseEntity<HandoverResponse> submit(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID profileId,
                                            @PathVariable UUID id, @Valid @RequestBody HandoverRequest body) {
        HandoverResponse result = service.submit(user.userId(), profileId, id, body);
        return ResponseEntity.created(URI.create("/api/v1/profiles/" + profileId + "/shifts/" + id + "/handover")).body(result);
    }

    @PostMapping("/{id}/handover/accept")
    HandoverResponse accept(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID profileId, @PathVariable UUID id) {
        return service.accept(user.userId(), profileId, id);
    }
}
