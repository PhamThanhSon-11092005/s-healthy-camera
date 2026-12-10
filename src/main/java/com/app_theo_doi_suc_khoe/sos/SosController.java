package com.app_theo_doi_suc_khoe.sos;

import io.swagger.v3.oas.annotations.tags.Tag;

import com.app_theo_doi_suc_khoe.auth.AccountPrincipal;
import com.app_theo_doi_suc_khoe.common.HistoryPage;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.util.UUID;
import static com.app_theo_doi_suc_khoe.sos.SosDtos.*;

@RestController
@Tag(name = "Yêu cầu hỗ trợ SOS")
@RequestMapping("/api/v1/profiles/{profileId}/sos-requests")
@RequiredArgsConstructor
public class SosController {
    private final SosService service;

    @PostMapping
    ResponseEntity<SosResponse> create(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID profileId,
                                       @RequestHeader(name = "Idempotency-Key", required = false) UUID submissionId,
                                       @Valid @RequestBody SosRequestBody body) {
        SosResponse result = service.create(user.userId(), profileId, body, submissionId);
        return ResponseEntity.created(URI.create("/api/v1/profiles/" + profileId + "/sos-requests/" + result.id())).body(result);
    }

    @GetMapping
    HistoryPage<SosResponse> list(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID profileId,
            @RequestParam(required = false) SosRequest.Status status,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return service.list(user.userId(), profileId, status, page, size);
    }

    @GetMapping("/{id}")
    SosResponse get(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID profileId, @PathVariable UUID id) {
        return service.get(user.userId(), profileId, id);
    }

    @PostMapping("/{id}/acknowledge")
    SosResponse acknowledge(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID profileId, @PathVariable UUID id) {
        return service.acknowledge(user.userId(), profileId, id);
    }
}
