package com.app_theo_doi_suc_khoe.camera;

import com.app_theo_doi_suc_khoe.camera.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import tools.jackson.databind.ObjectMapper;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

/** Opt-in native server test. Does not claim video playback or a real camera. */
@EnabledIfSystemProperty(named="camera.native-test",matches="true")
class MediaMtxNativeTest {
    @Test @EnabledIfSystemProperty(named="camera.synthetic-test",matches="true")
    void syntheticRtspProducesRealHlsPlaylistAndSegment()throws Exception {
        Path exe=Path.of("target/camera-tools/mediamtx/mediamtx.exe").toAbsolutePath();
        Path ffmpeg;
        try(var files=Files.walk(Path.of("target/camera-tools/ffmpeg"))){ffmpeg=files.filter(p->p.getFileName().toString().equals("ffmpeg.exe")).findFirst().orElseThrow().toAbsolutePath();}
        String ip=Collections.list(NetworkInterface.getNetworkInterfaces()).stream().filter(n->{try{return n.isUp()&&!n.isLoopback();}catch(Exception e){return false;}})
                .flatMap(n->Collections.list(n.getInetAddresses()).stream()).filter(a->a instanceof Inet4Address && a.isSiteLocalAddress()).map(InetAddress::getHostAddress).findFirst().orElseThrow();
        int sourcePort,apiPort,hlsPort;
        try(var a=new java.net.ServerSocket(0);var b=new java.net.ServerSocket(0);var c=new java.net.ServerSocket(0)){sourcePort=a.getLocalPort();apiPort=b.getLocalPort();hlsPort=c.getLocalPort();}
        String secret=UUID.randomUUID().toString().replace("-","");
        Path source=Files.createTempFile(Path.of("target/camera-tools"),"synthetic-source-", ".yml");
        Files.writeString(source,"logDestinations: []\nrtsp: yes\nrtspAddress: "+ip+":"+sourcePort+"\nrtspTransports: [tcp]\nrtmp: no\nwebrtc: no\nsrt: no\nhls: no\napi: no\nplayback: no\nauthInternalUsers:\n- user: publisher\n  pass: "+secret+"\n  permissions:\n  - action: publish\n  - action: read\npaths:\n  synthetic:\n    source: publisher\n");
        Path target=Files.createTempFile(Path.of("target/camera-tools"),"synthetic-target-", ".yml");
        Files.writeString(target,Files.readString(Path.of("deploy/mediamtx.yml")).replace(":9997","127.0.0.1:"+apiPort).replace(":8888","127.0.0.1:"+hlsPort));
        Process origin=null,destination=null,publisher=null;
        try {
            var originBuilder=new ProcessBuilder(exe.toString(),source.toAbsolutePath().toString()).redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD);
            originBuilder.environment().keySet().removeIf(k->k.startsWith("MTX_"));origin=originBuilder.start();
            var targetBuilder=new ProcessBuilder(exe.toString(),target.toAbsolutePath().toString()).redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD);
            targetBuilder.environment().keySet().removeIf(k->k.startsWith("MTX_"));
            targetBuilder.environment().put("MTX_AUTHINTERNALUSERS_0_USER","shealthy");targetBuilder.environment().put("MTX_AUTHINTERNALUSERS_0_PASS",secret);
            targetBuilder.environment().put("MTX_AUTHINTERNALUSERS_0_PERMISSIONS_0_ACTION","api");targetBuilder.environment().put("MTX_AUTHINTERNALUSERS_0_PERMISSIONS_1_ACTION","read");destination=targetBuilder.start();
            Thread.sleep(500);
            publisher=new ProcessBuilder(ffmpeg.toString(),"-loglevel","quiet","-re","-f","lavfi","-i","testsrc=size=320x240:rate=15","-an","-c:v","libopenh264","-pix_fmt","yuv420p","-g","15","-f","rtsp","-rtsp_transport","tcp","rtsp://publisher:"+secret+"@"+ip+":"+sourcePort+"/synthetic")
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            var cipher=new CameraSecretCipher("AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=");
            var client=new MediaMtxClient("http://127.0.0.1:"+apiPort,"http://127.0.0.1:"+hlsPort,"shealthy",secret,new ObjectMapper(),cipher,new CameraNetworkPolicy(ip,Integer.toString(sourcePort)));
            Camera camera=new Camera();camera.setStreamUrlEncrypted(cipher.encrypt("rtsp://"+ip+":"+sourcePort+"/synthetic",camera.getId()+":url"));
            camera.setUsernameEncrypted(cipher.encrypt("publisher",camera.getId()+":username"));camera.setPasswordEncrypted(cipher.encrypt(secret,camera.getId()+":password"));
            client.configure(camera);
            String master=new String(client.read(camera.getId(),"index.m3u8").bytes(),java.nio.charset.StandardCharsets.UTF_8);
            String variant=master.lines().filter(s->!s.isBlank()&&!s.startsWith("#")).findFirst().orElseThrow();
            String playlist=new String(client.read(camera.getId(),variant).bytes(),java.nio.charset.StandardCharsets.UTF_8);
            assertThat(playlist).contains("#EXTM3U","#EXTINF").doesNotContain("rtsp://",secret);
            String segment=playlist.lines().filter(s->!s.isBlank()&&!s.startsWith("#")).findFirst().orElseThrow();
            assertThat(client.read(camera.getId(),segment).bytes().length).isGreaterThan(100);
            client.remove(camera.getId());
        } finally {
            for(Process process:new Process[]{publisher,destination,origin})if(process!=null){process.destroy();if(!process.waitFor(3,java.util.concurrent.TimeUnit.SECONDS))process.destroyForcibly();}
            // Test-only source YAML contains temporary credentials: remove after stopping its process.
            Files.deleteIfExists(source);Files.deleteIfExists(target);
        }
    }
    @Test void realServerConfigurationAndDirectAccessProtection()throws Exception {
        Path exe=Path.of("target/camera-tools/mediamtx/mediamtx.exe");
        assertThat(exe).exists();
        int apiPort, hlsPort;
        try(var a=new java.net.ServerSocket(0);var b=new java.net.ServerSocket(0)){apiPort=a.getLocalPort();hlsPort=b.getLocalPort();}
        Path config=Files.createTempFile(Path.of("target/camera-tools"),"native-", ".yml");
        Files.writeString(config,Files.readString(Path.of("deploy/mediamtx.yml")).replace(":9997","127.0.0.1:"+apiPort).replace(":8888","127.0.0.1:"+hlsPort));
        String secret=UUID.randomUUID().toString();
        var pb=new ProcessBuilder(exe.toAbsolutePath().toString(),config.toAbsolutePath().toString());
        pb.environment().remove("MTX_AUTHINTERNALUSERS");
        pb.environment().put("MTX_AUTHINTERNALUSERS_0_USER","shealthy");
        pb.environment().put("MTX_AUTHINTERNALUSERS_0_PASS",secret);
        pb.environment().put("MTX_AUTHINTERNALUSERS_0_PERMISSIONS_0_ACTION","api");
        pb.environment().put("MTX_AUTHINTERNALUSERS_0_PERMISSIONS_1_ACTION","read");
        pb.redirectErrorStream(true).redirectOutput(Path.of("target/camera-tools/native-test.log").toFile());
        Process p=pb.start();
        try {
            var http=HttpClient.newBuilder().connectTimeout(Duration.ofMillis(300)).build();
            String api="http://127.0.0.1:"+apiPort,hls="http://127.0.0.1:"+hlsPort;
            HttpResponse<String> response=null;
            for(int i=0;i<50;i++)try{response=http.send(HttpRequest.newBuilder(URI.create(api+"/v3/info")).GET().build(),HttpResponse.BodyHandlers.ofString());break;}catch(Exception e){Thread.sleep(100);}
            assertThat(response).isNotNull();assertThat(response.statusCode()).isEqualTo(401);
            var cipher=new CameraSecretCipher("AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=");
            var client=new MediaMtxClient(api,hls,"shealthy",secret,new ObjectMapper(),cipher,new CameraNetworkPolicy("192.0.2.1","554"));
            Camera camera=new Camera();camera.setStreamUrlEncrypted(cipher.encrypt("rtsp://192.0.2.1/live",camera.getId()+":url"));
            client.configure(camera);client.configure(camera); // idempotent: does not interrupt an unchanged path
            response=http.send(HttpRequest.newBuilder(URI.create(hls+"/camera-"+camera.getId()+"/index.m3u8")).GET().build(),HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).isEqualTo(401);
            client.remove(camera.getId());client.remove(camera.getId());
        } finally {p.destroy();if(!p.waitFor(3,java.util.concurrent.TimeUnit.SECONDS))p.destroyForcibly();}
    }
}
