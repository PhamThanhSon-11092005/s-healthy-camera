package com.app_theo_doi_suc_khoe.camera;

import com.app_theo_doi_suc_khoe.auth.AccountPrincipal;
import com.app_theo_doi_suc_khoe.monitor.MonitorRuntime;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController @RequiredArgsConstructor @RequestMapping("/api/v1/cameras")
@Tag(name="Camera streaming", description="Protected WebRTC signaling and HLS. Explicit per-camera CAMERA_VIEW grant required for members.")
public class CameraStreamingController {
    private final CameraStreamingService streams;
    private final FamilyFaceService faces;
    private final MonitorRuntime runtime;
    private final CameraWebRtc webRtc;
    @Value("${app.streaming.pose-model}") private String poseModel;

    record ViewerRequest(@NotBlank @Email @Size(max = 254) String email) {}
    record WebRtcOffer(@NotBlank @Size(max = 32_768) String sdp) {
        @Override public String toString() { return "WebRtcOffer[redacted]"; }
    }
    record WebRtcAnswer(String sdp) {
        @Override public String toString() { return "WebRtcAnswer[redacted]"; }
    }

    @GetMapping("/viewable")
    List<CameraDtos.CameraResponse> list(@AuthenticationPrincipal AccountPrincipal u){return streams.list(u.userId());}
    @GetMapping("/{id}/status")
    CameraStreamingService.Status status(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID id){return streams.status(u.userId(),id);}
    @PostMapping("/{id}/check-connection")
    CameraStreamingService.Status check(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID id){return streams.check(u.userId(),id);}
    @GetMapping("/{id}/viewers")
    List<CameraStreamingService.Viewer> viewers(@AuthenticationPrincipal AccountPrincipal u, @PathVariable UUID id) {
        return streams.viewers(u.userId(), id);
    }
    @PostMapping("/{id}/viewers") @ResponseStatus(HttpStatus.NO_CONTENT)
    void grantByEmail(@AuthenticationPrincipal AccountPrincipal u, @PathVariable UUID id,
                      @Valid @RequestBody ViewerRequest request) {
        streams.grantByEmail(u.userId(), id, request.email());
    }
    @PutMapping("/{id}/viewers/{userId}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void grant(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID id,@PathVariable UUID userId){streams.grant(u.userId(),id,userId,true);}
    @DeleteMapping("/{id}/viewers/{userId}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void revoke(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID id,@PathVariable UUID userId){streams.grant(u.userId(),id,userId,false);}
    @PostMapping("/{id}/stream-sessions") @ResponseStatus(HttpStatus.CREATED)
    CameraStreamingService.Session start(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID id){return streams.start(u.userId(),id);}
    @DeleteMapping("/{id}/stream-sessions/{session}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void stop(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID id,@PathVariable UUID session) {
        streams.stop(u.userId(), id, session);
        webRtc.close(u, id, session);
    }
    @PostMapping("/{id}/stream-sessions/{session}/webrtc")
    ResponseEntity<WebRtcAnswer> offer(@AuthenticationPrincipal AccountPrincipal u, @PathVariable UUID id,
            @PathVariable UUID session, @RequestHeader("X-Stream-Token") String token, @Valid @RequestBody WebRtcOffer offer) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new WebRtcAnswer(webRtc.open(u, id, session, token, offer.sdp())));
    }
    @DeleteMapping("/{id}/stream-sessions/{session}/webrtc")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void closeWebRtc(@AuthenticationPrincipal AccountPrincipal u, @PathVariable UUID id, @PathVariable UUID session) {
        webRtc.close(u, id, session);
    }
    @GetMapping("/{id}/stream-sessions/{session}/pose-model")
    ResponseEntity<FileSystemResource> poseModel(@AuthenticationPrincipal AccountPrincipal u, @PathVariable UUID id,
            @PathVariable UUID session, @RequestHeader("X-Stream-Token") String token) {
        streams.requireSession(u.userId(), id, session, token);
        var model = new FileSystemResource(poseModel);
        if (!model.isReadable()) return ResponseEntity.notFound().build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_OCTET_STREAM).body(model);
    }
    @PostMapping("/{id}/stream-sessions/{session}/recognize")
    ResponseEntity<List<FamilyFaceService.Match>> recognize(@AuthenticationPrincipal AccountPrincipal u,
            @PathVariable UUID id, @PathVariable UUID session, @RequestHeader("X-Stream-Token") String token,
            @Valid @RequestBody FamilyFaceService.Batch request) {
        var camera = streams.requireSession(u.userId(), id, session, token);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(faces.recognize(camera, u.userId(), request));
    }
    @GetMapping("/{id}/stream-sessions/{session}/pose")
    ResponseEntity<MonitorRuntime.DisplayFrame> pose(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID id,
            @PathVariable UUID session, @RequestHeader("X-Stream-Token") String token,
            @RequestParam @Positive long mediaTimeMs) {
        var camera = streams.requireSession(user.userId(), id, session, token);
        return runtime.find(id, mediaTimeMs)
                .map(frame -> {
                    var ids = frame.poses().stream().map(MonitorRuntime.Pose::profileId)
                            .filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.toSet());
                    var names = faces.displayNames(camera, user.userId(), ids);
                    var poses = frame.poses().stream().map(p -> new MonitorRuntime.DisplayPose(p.points(),
                            p.profileId() == null ? null : names.get(p.profileId()))).toList();
                    return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                            .body(new MonitorRuntime.DisplayFrame(frame.mediaTimeMs(), poses));
                })
                .orElseGet(() -> ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build());
    }

    @GetMapping("/{id}/stream-sessions/{session}/hls/{file}")
    ResponseEntity<byte[]> read(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID id,@PathVariable UUID session,
                                @PathVariable String file,@RequestHeader("X-Stream-Token") String token){
        var result=streams.read(u.userId(),id,session,token,file);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.parseMediaType(result.type())).body(result.bytes());
    }
}
