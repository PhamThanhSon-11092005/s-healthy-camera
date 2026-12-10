package com.app_theo_doi_suc_khoe.integration;

import com.app_theo_doi_suc_khoe.camera.CameraNetworkPolicy;
import com.app_theo_doi_suc_khoe.camera.MediaMtxClient;
import com.app_theo_doi_suc_khoe.common.ApiException;
import org.junit.jupiter.api.*;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.HttpStatus;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class CameraStreamingIntegrationTest extends NewModulesTestSupport {
    @MockitoBean MediaMtxClient media;
    Account owner,member,outsider;String profile,camera;
    @BeforeEach void setup()throws Exception {
        owner=account("camera-owner@test.vn");member=account("camera-member@test.vn");outsider=account("camera-other@test.vn");
        profile=profile(owner);share(owner,profile,"camera-member@test.vn");
        camera=call(post("/api/v1/cameras"),owner,body(true),201).path("id").asText();
        when(media.read(any(),any())).thenReturn(new MediaMtxClient.Media("#EXTM3U\nstream.m3u8\n".getBytes(),"application/vnd.apple.mpegurl"));
    }
    Map<String,Object> body(boolean enabled){return Map.of("profileId",profile,"name","Living room","streamUrl","rtsp://192.168.10.15/live","username","camera-user","password","camera-secret","enabled",enabled);}
    String base(){return "/api/v1/cameras/"+camera;}
    void grant()throws Exception{call(put(base()+"/viewers/"+member.id()),owner,null,204);}
    @Test void webRtcValidatesSessionAndDisconnectsOnStop() throws Exception {
        UUID peer = UUID.randomUUID();
        UUID cameraId = UUID.fromString(camera);
        String cleanOffer = "v=0\r\nm=video 9 UDP/TLS/RTP/SAVPF 96\r\na=recvonly\r\n";
        String offer = cleanOffer + "a=candidate:1 1 udp 1 192.168.0.7 1234 typ host\r\n";
        when(media.openWebRtc(cameraId, cleanOffer)).thenReturn(new MediaMtxClient.WebRtcPeer(peer, "v=0\r\n"));
        var session = call(post(base() + "/stream-sessions"), owner, null, 201);
        String view = base() + "/stream-sessions/" + session.path("id").asText();
        String token = session.path("streamToken").asText();
        call(post(view + "/webrtc").header("X-Stream-Token", token), outsider, Map.of("sdp", offer), 404);
        call(post(view + "/webrtc").header("X-Stream-Token", "changed"), owner, Map.of("sdp", offer), 410);
        var response = call(post(view + "/webrtc").header("X-Stream-Token", token), owner, Map.of("sdp", offer), 200);
        assertThat(response.path("sdp").asText()).isEqualTo("v=0\r\n");
        assertThat(response.toString()).doesNotContain(peer.toString());
        call(delete(view + "/webrtc"), outsider, null, 204);
        verify(media, never()).closeWebRtc(cameraId, peer);
        call(delete(view), owner, null, 204);
        verify(media).closeWebRtc(cameraId, peer);
    }

    @Test void webRtcRevocationDisconnectsTheActivePeer() throws Exception {
        grant();
        UUID peer = UUID.randomUUID();
        UUID cameraId = UUID.fromString(camera);
        String offer = "v=0\r\nm=video 9 UDP/TLS/RTP/SAVPF 96\r\na=recvonly\r\n";
        when(media.openWebRtc(cameraId, offer)).thenReturn(new MediaMtxClient.WebRtcPeer(peer, "v=0\r\n"));
        var session = call(post(base() + "/stream-sessions"), member, null, 201);
        String view = base() + "/stream-sessions/" + session.path("id").asText();
        call(post(view + "/webrtc").header("X-Stream-Token", session.path("streamToken").asText()),
                member, Map.of("sdp", offer), 200);
        call(delete(base() + "/viewers/" + member.id()), owner, null, 204);
        verify(media, timeout(6000)).closeWebRtc(cameraId, peer);
    }
    @Test void ownerCanReadProtectedPlaylistAndSegmentsWithoutSecrets()throws Exception{
        var s=call(post(base()+"/stream-sessions"),owner,null,201);
        assertThat(s.toString()).doesNotContain("rtsp:","camera-secret","camera-user");
        mvc.perform(get(s.path("playlist").asText()).header("X-Stream-Token",s.path("streamToken").asText()).header("Authorization","Bearer "+owner.token()))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"));
        mvc.perform(get(s.path("playlist").asText()).header("X-Stream-Token",s.path("streamToken").asText())).andExpect(status().isUnauthorized());
        call(get(s.path("playlist").asText()).header("X-Stream-Token","wrong"),owner,null,410);
        var segment=s.path("playlist").asText().replace("index.m3u8","seg1.mp4");
        call(get(segment).header("X-Stream-Token","wrong"),owner,null,410);
    }
    @Test void explicitGrantAndProfileScopeRequired()throws Exception{
        call(post(base()+"/stream-sessions"),outsider,null,404);
        call(post(base()+"/stream-sessions"),member,null,403);
        grant();call(post(base()+"/stream-sessions"),member,null,201);
        assertThat(call(get("/api/v1/cameras/viewable"),member,null,200).size()).isEqualTo(1);
    }
    @Test void grantRevocationAndRegrantCannotResurrectSession()throws Exception{
        grant();var s=call(post(base()+"/stream-sessions"),member,null,201);
        call(delete(base()+"/viewers/"+member.id()),owner,null,204);
        call(get(s.path("playlist").asText()).header("X-Stream-Token",s.path("streamToken").asText()),member,null,403);
        grant();call(get(s.path("playlist").asText()).header("X-Stream-Token",s.path("streamToken").asText()),member,null,410);
    }
    @Test void sharingRevocationInvalidatesImmediatelyAndRemovesGrant()throws Exception{
        grant();var s=call(post(base()+"/stream-sessions"),member,null,201);
        call(delete("/api/v1/profiles/"+profile+"/caregivers/"+member.id()),owner,null,204);
        call(get(s.path("playlist").asText()).header("X-Stream-Token",s.path("streamToken").asText()),member,null,404);
        share(owner,profile,"camera-member@test.vn");call(post(base()+"/stream-sessions"),member,null,403);
    }
    @Test void disabledCameraCannotStart()throws Exception{
        call(put(base()),owner,body(false),200);call(post(base()+"/stream-sessions"),owner,null,409);
        verify(media,never()).configure(any());
    }
    @Test void offlineAndServerFailureAreSafeAndDistinct()throws Exception{
        when(media.read(any(),any())).thenThrow(new ApiException(HttpStatus.BAD_GATEWAY,"Camera source unavailable or codec unsupported."));
        assertThat(call(post(base()+"/check-connection"),owner,null,200).path("state").asText()).isEqualTo("OFFLINE");
        doThrow(new ApiException(HttpStatus.SERVICE_UNAVAILABLE,"Streaming server unavailable or not configured.")).when(media).configure(any());
        assertThat(call(post(base()+"/check-connection"),owner,null,200).path("state").asText()).isEqualTo("ERROR");
        call(post(base()+"/stream-sessions"),owner,null,503);
    }
    @Test void expiryCloseAndSessionLimits()throws Exception{
        var s=call(post(base()+"/stream-sessions"),owner,null,201);UUID id=UUID.fromString(s.path("id").asText());
        jdbc.update("UPDATE camera_stream_sessions SET expires_at=? WHERE id=?",java.sql.Timestamp.from(java.time.Instant.EPOCH),id);
        call(get(s.path("playlist").asText()).header("X-Stream-Token",s.path("streamToken").asText()),owner,null,410);
        call(delete(base()+"/stream-sessions/"+id),owner,null,204);call(delete(base()+"/stream-sessions/"+id),owner,null,204);
        for(int i=0;i<4;i++)call(post(base()+"/stream-sessions"),owner,null,201);
        call(post(base()+"/stream-sessions"),owner,null,429);
    }
    @Test void demoAndPlayerAreProtected()throws Exception{
        mvc.perform(get("/api/v1/camera-demo")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/camera-demo/hls.min.js")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/camera-demo").header("Authorization","Bearer "+owner.token())).andExpect(status().isOk());
    }
    @Test void networkPolicyRejectsLocalMetadataDnsAndUnlistedPorts(){
        var policy=new CameraNetworkPolicy("192.168.10.15,127.0.0.1,169.254.169.254,100.100.100.200","554");
        assertThat(policy.validate("rtsp://192.168.10.15/live").getHost()).isEqualTo("192.168.10.15");
        for(String source:List.of("rtsp://127.0.0.1/live","rtsp://169.254.169.254/live","rtsp://100.100.100.200/live","rtsp://localhost/live","rtsp://192.168.10.15:5432/live","rtsp://192.168.10.16/live"))
            assertThatThrownBy(()->policy.validate(source)).isInstanceOf(ApiException.class);
    }

    @Test void familyCameraDoesNotRequireOrDependOnAProfile() throws Exception {
        String family = familyCamera(outsider);
        String email = "camera-member@test.vn";
        call(post(family + "/stream-sessions"), member, null, 404);
        call(post(family + "/viewers"), outsider, Map.of("email", email), 204);
        assertThat(call(get(family + "/viewers"), outsider, null, 200).get(0).path("email").asText()).isEqualTo(email);
        call(get(family + "/viewers"), member, null, 404);
        var session = call(post(family + "/stream-sessions"), member, null, 201);
        call(delete(family + "/viewers/" + member.id()), outsider, null, 204);
        call(get(session.path("playlist").asText()).header("X-Stream-Token", session.path("streamToken").asText()),
                member, null, 404);

        String shared = familyCamera(owner);
        call(delete("/api/v1/profiles/" + profile), owner, null, 204);
        call(get(shared), owner, null, 200);
    }

    @Test void recognitionIsScopedToTheSessionAndAuthorizedProfileNames() throws Exception {
        String family = familyCamera(owner);
        String secondProfile = profile(owner);
        String templates = "/api/v1/family/face-templates";
        var first = Collections.nCopies(128, 0.1f);
        var second = Collections.nCopies(128, -0.1f);
        var unknown = Collections.nCopies(128, 0.2f);
        call(put(templates + "/" + profile), member, Map.of("descriptors", List.of(first), "consent", true), 404);
        call(put(templates + "/" + profile), owner, Map.of("descriptors", List.of(List.of(0.1f)), "consent", true), 400);
        call(put(templates + "/" + profile), owner, Map.of("descriptors", List.of(first)), 400);
        call(put(templates + "/" + profile), owner, Map.of("descriptors", List.of(first), "consent", true), 204);
        call(put(templates + "/" + secondProfile), owner, Map.of("descriptors", List.of(second), "consent", true), 204);
        assertThat(call(get(templates), owner, null, 200).size()).isEqualTo(2);
        assertThat(call(get(templates), member, null, 200).isEmpty()).isTrue();
        assertThat(jdbc.queryForObject("SELECT descriptor_encrypted FROM family_face_templates WHERE profile_id=?",
                String.class, UUID.fromString(profile))).startsWith("v1:");

        var ownerSession = call(post(family + "/stream-sessions"), owner, null, 201);
        String recognize = family + "/stream-sessions/" + ownerSession.path("id").asText() + "/recognize";
        var inputs = Map.of("descriptors", List.of(first, second, unknown));
        call(post(recognize).header("X-Stream-Token", "wrong"), owner, inputs, 410);
        var token = ownerSession.path("streamToken").asText();
        var result = call(post(recognize).header("X-Stream-Token", token), owner, inputs, 200);
        assertThat(result.get(0).path("profileId").asText()).isEqualTo(profile);
        assertThat(result.get(1).path("profileId").asText()).isEqualTo(secondProfile);
        assertThat(result.get(2).path("profileId").isNull()).isTrue();
        assertThat(result.toString()).doesNotContain("descriptor");

        call(post(family + "/viewers"), owner, Map.of("email", "camera-member@test.vn"), 204);
        call(post(recognize).header("X-Stream-Token", token), member, inputs, 410);
        var memberSession = call(post(family + "/stream-sessions"), member, null, 201);
        var memberResult = call(post(family + "/stream-sessions/" + memberSession.path("id").asText() + "/recognize")
                .header("X-Stream-Token", memberSession.path("streamToken").asText()), member, inputs, 200);
        assertThat(memberResult.get(0).path("profileId").asText()).isEqualTo(profile);
        assertThat(memberResult.get(1).path("profileId").isNull()).isTrue();

        call(delete(templates + "/" + profile), owner, null, 204);
        var afterRemoval = call(post(recognize).header("X-Stream-Token", token), owner, inputs, 200);
        assertThat(afterRemoval.get(0).path("profileId").isNull()).isTrue();
    }

    private String familyCamera(Account account) throws Exception {
        var request = Map.of("name", "Family living room", "streamUrl", "rtsp://192.168.10.15/live", "enabled", true);
        var created = call(post("/api/v1/cameras"), account, request, 201);
        assertThat(created.path("profileId").isNull()).isTrue();
        return "/api/v1/cameras/" + created.path("id").asText();
    }
}
