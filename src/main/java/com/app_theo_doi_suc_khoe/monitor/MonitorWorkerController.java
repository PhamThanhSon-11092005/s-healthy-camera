package com.app_theo_doi_suc_khoe.monitor;

import com.app_theo_doi_suc_khoe.camera.CameraMonitorLease;
import com.app_theo_doi_suc_khoe.camera.CameraRepository;
import com.app_theo_doi_suc_khoe.camera.FamilyFaceService;
import com.app_theo_doi_suc_khoe.common.ApiException;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;
import static com.app_theo_doi_suc_khoe.monitor.MonitorDtos.*;

@Hidden
@RestController
@RequestMapping("/api/internal/monitor")
@RequiredArgsConstructor
class MonitorWorkerController {
    private static final String KEY = "X-Monitor-Key";
    private final CameraMonitorLease leases;
    private final CameraRepository cameras;
    private final FamilyFaceService faces;
    private final MonitorAlerts alerts;
    private final MonitorVoice voice;
    private final MonitorRuntime runtime;

    @PostMapping("/{cameraId}/lease")
    ResponseEntity<CameraMonitorLease.Lease> lease(@PathVariable UUID cameraId, @RequestHeader(value=KEY, required=false) String key,
                                   @RequestParam(required=false) UUID current,
                                   @RequestParam(defaultValue="false") boolean replay) {
        leases.authorize(key, cameraId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(leases.renew(cameraId, current, replay));
    }

    @DeleteMapping("/{cameraId}/leases/{leaseId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void release(@PathVariable UUID cameraId, @PathVariable UUID leaseId,
                 @RequestHeader(value=KEY, required=false) String key) {
        leases.authorize(key, cameraId);
        leases.release(cameraId, leaseId);
    }

    @GetMapping("/{cameraId}/leases/{leaseId}/hls/{file}")
    ResponseEntity<byte[]> media(@PathVariable UUID cameraId, @PathVariable UUID leaseId, @PathVariable String file,
                                 @RequestHeader(value=KEY, required=false) String key) {
        leases.authorize(key, cameraId);
        var body = leases.read(cameraId, leaseId, file);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(body.type())).body(body.bytes());
    }

    @PostMapping("/{cameraId}/leases/{leaseId}/events")
    EventReceipt event(@PathVariable UUID cameraId, @PathVariable UUID leaseId,
                       @RequestHeader(value=KEY, required=false) String key, @Valid @RequestBody Detection body) {
        leases.authorize(key, cameraId);
        return alerts.record(cameraId, leaseId, body);
    }

    @PostMapping("/{cameraId}/leases/{leaseId}/recognize")
    List<UUID> recognize(@PathVariable UUID cameraId, @PathVariable UUID leaseId,
                         @RequestHeader(value=KEY, required=false) String key,
                         @Valid @RequestBody FamilyFaceService.Batch body) {
        leases.authorize(key, cameraId);
        leases.requireActive(cameraId, leaseId, false);
        var camera = cameras.findById(cameraId).orElseThrow(ApiException::notFound);
        return faces.recognize(camera, camera.getOwnerId(), body).stream().map(FamilyFaceService.Match::profileId).toList();
    }

    @PostMapping("/{cameraId}/leases/{leaseId}/observation")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void observation(@PathVariable UUID cameraId, @PathVariable UUID leaseId,
                     @RequestHeader(value=KEY, required=false) String key, @Valid @RequestBody MonitorRuntime.Report report) {
        leases.authorize(key, cameraId);
        runtime.observe(cameraId, leaseId, report);
    }

    @PostMapping("/mock-voice/{callId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void callback(@PathVariable UUID callId, @RequestParam String digit,
                  @RequestHeader(value="X-Mock-Signature", required=false) String signature) {
        voice.callback(callId, digit, signature);
    }
}

