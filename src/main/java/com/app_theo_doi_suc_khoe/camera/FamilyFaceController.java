package com.app_theo_doi_suc_khoe.camera;

import com.app_theo_doi_suc_khoe.auth.AccountPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/family/face-templates")
public class FamilyFaceController {
    private final FamilyFaceService faces;

    @GetMapping
    ResponseEntity<List<UUID>> list(@AuthenticationPrincipal AccountPrincipal user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(faces.enrolled(user.userId()));
    }

    @PutMapping("/{profileId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void enroll(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID profileId,
                @Valid @RequestBody FamilyFaceService.Enrollment request) {
        faces.enroll(user.userId(), profileId, request);
    }

    @GetMapping("/{profileId}/settings")
    FamilyFaceService.Settings settings(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID profileId) {
        return faces.settings(user.userId(), profileId);
    }

    @PutMapping("/{profileId}/settings")
    FamilyFaceService.Settings settings(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID profileId,
                                       @Valid @RequestBody FamilyFaceService.Settings request) {
        return faces.settings(user.userId(), profileId, request);
    }

    @DeleteMapping("/{profileId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID profileId) {
        faces.remove(user.userId(), profileId);
    }
}
