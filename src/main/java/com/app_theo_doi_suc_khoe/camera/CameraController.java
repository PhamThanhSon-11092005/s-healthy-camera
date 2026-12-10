package com.app_theo_doi_suc_khoe.camera;

import io.swagger.v3.oas.annotations.tags.Tag;

import com.app_theo_doi_suc_khoe.auth.AccountPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.util.*;
import static com.app_theo_doi_suc_khoe.camera.CameraDtos.*;

@RestController
@Tag(name = "Cấu hình camera", description = "Camera dùng chung thuộc tài khoản quản lý. Bỏ qua profileId khi thiết lập camera gia đình.")
@RequestMapping("/api/v1/cameras")
@RequiredArgsConstructor
public class CameraController {
    private final CameraService service;

    @GetMapping
    List<CameraResponse> list(@AuthenticationPrincipal AccountPrincipal user,
                              @RequestParam(required = false) UUID profileId) {
        return service.list(user.userId(), profileId);
    }

    @PostMapping
    ResponseEntity<CameraResponse> create(@AuthenticationPrincipal AccountPrincipal user,
                                          @Valid @RequestBody CameraRequest request) {
        CameraResponse result = service.create(user.userId(), request);
        return ResponseEntity.created(URI.create("/api/v1/cameras/" + result.id())).body(result);
    }

    @GetMapping("/{id}")
    CameraResponse get(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID id) {
        return service.get(user.userId(), id);
    }

    @PutMapping("/{id}")
    CameraResponse update(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID id,
                          @Valid @RequestBody CameraRequest request) {
        return service.update(user.userId(), id, request);
    }

    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID id) {
        service.delete(user.userId(), id);
    }
}
