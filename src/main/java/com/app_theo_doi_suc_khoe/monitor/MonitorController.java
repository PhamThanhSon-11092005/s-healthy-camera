package com.app_theo_doi_suc_khoe.monitor;

import com.app_theo_doi_suc_khoe.auth.AccountPrincipal;
import com.app_theo_doi_suc_khoe.camera.CameraMonitorLease;
import com.app_theo_doi_suc_khoe.camera.CameraStreamingService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;
import static com.app_theo_doi_suc_khoe.monitor.MonitorDtos.*;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
class MonitorController {
    private final MonitorAlerts alerts;
    private final CameraStreamingService streaming;
    private final CameraMonitorLease leases;
    private final MonitorRuntime runtime;

    @GetMapping("/cameras/{cameraId}/monitoring/status")
    MonitorRuntime.Summary status(@AuthenticationPrincipal AccountPrincipal account, @PathVariable UUID cameraId) {
        streaming.requireViewer(account.userId(), cameraId);
        return runtime.summary(cameraId);
    }

    @GetMapping("/ai-alerts")
    List<Alert> list(@AuthenticationPrincipal AccountPrincipal account,
                     @RequestParam(defaultValue="0") @Min(0) @Max(10000) int offset) {
        return alerts.list(account.userId(), offset);
    }

    @PostMapping("/ai-alerts/{id}/acknowledge")
    Alert acknowledge(@AuthenticationPrincipal AccountPrincipal account, @PathVariable UUID id) {
        return alerts.acknowledge(account.userId(), id);
    }

    @PutMapping("/ai-alerts/{id}/profile")
    Alert link(@AuthenticationPrincipal AccountPrincipal account, @PathVariable UUID id, @Valid @RequestBody Link body) {
        return alerts.link(account.userId(), id, body.profileId());
    }

    @PutMapping("/ai-alerts/{id}/check-result")
    Alert check(@AuthenticationPrincipal AccountPrincipal account, @PathVariable UUID id, @Valid @RequestBody CheckResult body) {
        return alerts.check(account.userId(), id, body);
    }

    @GetMapping("/cameras/{cameraId}/monitoring")
    Settings settings(@AuthenticationPrincipal AccountPrincipal account, @PathVariable UUID cameraId) {
        return new Settings(streaming.requireViewer(account.userId(), cameraId).isEnabled());
    }

    @PutMapping("/cameras/{cameraId}/monitoring")
    Settings enable(@AuthenticationPrincipal AccountPrincipal account, @PathVariable UUID cameraId,
                    @Valid @RequestBody Settings body) {
        leases.validateMonitoringRequest(account.userId(), cameraId, body.enabled());
        return body;
    }
}

