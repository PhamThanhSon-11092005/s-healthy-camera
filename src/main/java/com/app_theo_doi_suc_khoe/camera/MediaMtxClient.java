package com.app_theo_doi_suc_khoe.camera;

import com.app_theo_doi_suc_khoe.common.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;

@Component
public class MediaMtxClient {
    private final String api, hls, authorization;
    private final String rtspReaderPassword;
    @Value("${app.streaming.webrtc-url:http://127.0.0.1:8889}") private String webrtc;
    @Value("${app.streaming.rtsp-port:8554}") private int rtspPort;
    @Value("${app.streaming.monitor-transport:rtsp}") private String monitorTransport;
    private final ObjectMapper json;
    private final CameraSecretCipher cipher;
    private final CameraNetworkPolicy policy;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    public MediaMtxClient(@Value("${app.streaming.api-url:http://127.0.0.1:9997}") String api,
                          @Value("${app.streaming.hls-url:http://127.0.0.1:8888}") String hls,
                          @Value("${app.streaming.internal-user:shealthy}") String user,
                          @Value("${app.streaming.internal-password:}") String password,
                          ObjectMapper json, CameraSecretCipher cipher, CameraNetworkPolicy policy) {
        this.api=api; this.hls=hls; this.json=json; this.cipher=cipher; this.policy=policy;
        authorization = password.isBlank() ? "" : "Basic " + Base64.getEncoder().encodeToString((user+":"+password).getBytes(StandardCharsets.UTF_8));
        rtspReaderPassword = password.isBlank() ? "" : MonitorRtsp.readerPassword(password);
    }
    public String path(UUID id) { return "camera-"+id; }
    String monitorRtspUrl(UUID cameraId) {
        if (!"rtsp".equalsIgnoreCase(monitorTransport) || rtspReaderPassword.isEmpty() || rtspPort < 1 || rtspPort > 65535)
            return null;
        return "rtsp://" + MonitorRtsp.USER + ":" + rtspReaderPassword + "@127.0.0.1:" + rtspPort + "/" + path(cameraId);
    }
    public void configure(Camera c) {
        URI source = policy.validate(cipher.decrypt(c.getStreamUrlEncrypted(), c.getId()+":url"));
        String user=cipher.decrypt(c.getUsernameEncrypted(), c.getId()+":username");
        String pass=cipher.decrypt(c.getPasswordEncrypted(), c.getId()+":password");
        String raw=source.toASCIIString();
        if(user!=null) {
            String info=encode(user)+":"+encode(pass)+"@";
            raw=raw.replaceFirst("://", "://"+java.util.regex.Matcher.quoteReplacement(info));
        }
        var body=Map.of("source",raw,"sourceOnDemand",true,"sourceOnDemandStartTimeout","8s",
                "sourceOnDemandCloseAfter","5s","rtspTransport","tcp","maxReaders",8);
        var exists=request(api+"/v3/config/paths/get/"+path(c.getId()),"GET",null);
        if(exists.statusCode()!=200 && exists.statusCode()!=404) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,"Streaming control API rejected request (HTTP "+exists.statusCode()+").");
        if(exists.statusCode()==200 && raw.equals(json.readTree(exists.body()).path("source").asText())) return;
        var response=request(api+"/v3/config/paths/"+(exists.statusCode()==200?"replace/":"add/")+path(c.getId()),"POST",json.writeValueAsBytes(body));
        if(response.statusCode()!=200) throw unavailable();
    }
    private static String encode(String s) { return URLEncoder.encode(s,StandardCharsets.UTF_8).replace("+","%20"); }
    public record Media(byte[] bytes,String type) {}
    public Media read(UUID camera,String file) {
        // No upstream-controlled origin, traversal or query forwarding. Classic fMP4 HLS only.
        if (!file.matches("[a-zA-Z0-9_-]+\\.(m3u8|mp4|m4s|ts)")) throw ApiException.notFound();
        var r=request(hls+"/"+path(camera)+"/"+file,"GET",null);
        if(r.statusCode()!=200) throw new ApiException(HttpStatus.BAD_GATEWAY,"Camera source unavailable or codec unsupported.");
        String type=file.endsWith("m3u8")?"application/vnd.apple.mpegurl":file.endsWith("ts")?"video/mp2t":"video/mp4";
        if(file.endsWith("m3u8")) {
            String playlist=new String(r.body(),StandardCharsets.UTF_8);
            for(String line:playlist.split("\\R")) {
                if(!line.isBlank() && !line.startsWith("#") && !line.matches("[a-zA-Z0-9_-]+\\.(m3u8|mp4|m4s|ts)")) throw unavailable();
                var m=java.util.regex.Pattern.compile("URI=\"([^\"]+)\"").matcher(line);
                while(m.find()) if(!m.group(1).matches("[a-zA-Z0-9_-]+\\.(m3u8|mp4|m4s|ts)")) throw unavailable();
            }
        }
        return new Media(r.body(),type);
    }
    public void remove(UUID id) {
        var r=request(api+"/v3/config/paths/delete/"+path(id),"DELETE",null);
        if(r.statusCode()!=200 && r.statusCode()!=404) throw unavailable();
    }
    public record WebRtcPeer(UUID secret, String answer) {
        @Override public String toString() { return "WebRtcPeer[redacted]"; }
    }

    public WebRtcPeer openWebRtc(UUID cameraId, String offer) {
        String prefix = "/" + path(cameraId) + "/whep";
        var response = request(webrtc + prefix, "POST", offer.getBytes(StandardCharsets.UTF_8), "application/sdp");
        if (response.statusCode() != 201) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Không mở được WebRTC từ nguồn camera.");
        }
        String location = response.headers().firstValue("Location").orElse("");
        String pathPrefix = prefix + "/";
        if (!location.startsWith(pathPrefix) || !location.substring(pathPrefix.length()).matches("[0-9a-fA-F-]{36}")) {
            throw unavailable();
        }
        try {
            return new WebRtcPeer(UUID.fromString(location.substring(pathPrefix.length())),
                    new String(response.body(), StandardCharsets.UTF_8));
        } catch (IllegalArgumentException invalid) {
            throw unavailable();
        }
    }

    public void closeWebRtc(UUID cameraId, UUID secret) {
        var response = request(webrtc + "/" + path(cameraId) + "/whep/" + secret, "DELETE", null, "application/json", 2);
        if (response.statusCode() != 200 && response.statusCode() != 204 && response.statusCode() != 404) throw unavailable();
    }

    private HttpResponse<byte[]> request(String url,String method,byte[] body) {
        return request(url, method, body, "application/json");
    }

    private HttpResponse<byte[]> request(String url, String method, byte[] body, String contentType) {
        return request(url, method, body, contentType, 12);
    }

    private HttpResponse<byte[]> request(String url, String method, byte[] body, String contentType, long timeoutSeconds) {
        if(authorization.isEmpty()) throw unavailable();
        try {
            var req=HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(timeoutSeconds))
                    .header("Authorization",authorization).header("Content-Type",contentType)
                    .method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofByteArray(body)).build();
            // Bound bytes as well as duration: a camera segment cannot exhaust the JVM heap.
            var pending=client.sendAsync(req,info -> new LimitedBody());
            try {return pending.get(timeoutSeconds,java.util.concurrent.TimeUnit.SECONDS);}
            catch(Exception e){pending.cancel(true);throw e;}
        } catch(InterruptedException e) {Thread.currentThread().interrupt();throw unavailable();}
        catch(Exception e) {throw unavailable();}
    }
    private static class LimitedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final java.util.concurrent.CompletableFuture<byte[]> result=new java.util.concurrent.CompletableFuture<>();
        private final java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();
        private java.util.concurrent.Flow.Subscription subscription;
        public java.util.concurrent.CompletionStage<byte[]> getBody(){return result;}
        public void onSubscribe(java.util.concurrent.Flow.Subscription s){subscription=s;s.request(1);}
        public void onNext(List<java.nio.ByteBuffer> buffers){
            for(var buffer:buffers){
                if(bytes.size()+buffer.remaining()>16*1024*1024){subscription.cancel();result.completeExceptionally(unavailable());return;}
                byte[] chunk=new byte[buffer.remaining()];buffer.get(chunk);bytes.writeBytes(chunk);
            }
            subscription.request(1);
        }
        public void onError(Throwable t){result.completeExceptionally(t);}
        public void onComplete(){result.complete(bytes.toByteArray());}
    }
    static ApiException unavailable(){return new ApiException(HttpStatus.SERVICE_UNAVAILABLE,"Streaming server unavailable or not configured.");}
}
