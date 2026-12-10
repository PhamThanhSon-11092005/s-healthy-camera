package com.app_theo_doi_suc_khoe.sharing;

import io.swagger.v3.oas.annotations.tags.Tag;

import com.app_theo_doi_suc_khoe.auth.AccountPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.util.*;
import static com.app_theo_doi_suc_khoe.sharing.CareTeamService.*;

@RestController
@Tag(name = "Chia sẻ cho người thân", description = "Chia sẻ hồ sơ với người thân đã có tài khoản; chủ hồ sơ quản lý quyền truy cập.")
@RequestMapping("/api/v1/profiles/{profileId}/caregivers")
@RequiredArgsConstructor
public class CareTeamController {
    private final CareTeamService service;

    @GetMapping
    List<CaregiverResponse> list(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID profileId) {
        return service.list(user.userId(), profileId);
    }

    @PostMapping
    ResponseEntity<CaregiverResponse> add(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID profileId,
                                          @Valid @RequestBody AddCaregiverRequest body) {
        CaregiverResponse result = service.add(user.userId(), profileId, body);
        return ResponseEntity.created(URI.create("/api/v1/profiles/" + profileId + "/caregivers/" + result.userId())).body(result);
    }

    @DeleteMapping("/{userId}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID profileId, @PathVariable UUID userId) {
        service.remove(user.userId(), profileId, userId);
    }
}
