package com.app_theo_doi_suc_khoe.notification;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Component
class BrowserPushTransport {
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    private final Clock clock;
    private final ObjectMapper json;
    @Value("${app.push.public-key:}") private String publicKey;
    @Value("${app.push.private-key:}") private String privateKey;
    @Value("${app.push.subject:}") private String subject;

    BrowserPushTransport(Clock clock, ObjectMapper json) {
        this.clock = clock;
        this.json = json;
    }

    String publicKey() { return publicKey; }

    boolean configured() {
        if (!publicKey.matches("[A-Za-z0-9_-]{87}") || privateKey.isBlank()
                || !(subject.startsWith("mailto:") || subject.startsWith("https:"))) return false;
        try {
            signingKey();
            return Base64.getUrlDecoder().decode(publicKey)[0] == 4;
        } catch (GeneralSecurityException | IllegalArgumentException error) {
            return false;
        }
    }

    static URI destination(String address) {
        try {
            URI uri = URI.create(address);
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            if (!"https".equals(uri.getScheme()) || uri.getPort() != -1 || uri.getRawUserInfo() != null
                    || uri.getFragment() != null || uri.getRawPath().length() < 2
                    || !(host.equals("fcm.googleapis.com") || host.equals("updates.push.services.mozilla.com")
                    || host.equals("web.push.apple.com") || host.endsWith(".push.apple.com")
                    || host.endsWith(".notify.windows.com"))) throw new IllegalArgumentException();
            return uri;
        } catch (RuntimeException error) {
            throw com.app_theo_doi_suc_khoe.common.ApiException.badRequest("Địa chỉ đăng ký Web Push chưa được hỗ trợ.");
        }
    }

    int send(String endpoint, UUID notification) throws IOException, InterruptedException, GeneralSecurityException {
        URI destination = destination(endpoint);
        var request = HttpRequest.newBuilder(destination).timeout(Duration.ofSeconds(6))
                .header("TTL", "60").header("Topic", notification.toString().replace("-", ""))
                .header("Authorization", authorization(destination))
                .POST(HttpRequest.BodyPublishers.noBody()).build();
        return http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private PrivateKey signingKey() throws GeneralSecurityException {
        return KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(Base64.getUrlDecoder().decode(privateKey)));
    }

    private String authorization(URI destination) throws GeneralSecurityException {
        String jwt = ENCODER.encodeToString("{\"typ\":\"JWT\",\"alg\":\"ES256\"}".getBytes(StandardCharsets.UTF_8)) + "."
                + ENCODER.encodeToString(json.writeValueAsBytes(Map.of("aud", "https://" + destination.getHost(),
                        "exp", clock.instant().plus(Duration.ofHours(2)).getEpochSecond(), "sub", subject)));
        Signature signer = Signature.getInstance("SHA256withECDSAinP1363Format");
        signer.initSign(signingKey());
        signer.update(jwt.getBytes(StandardCharsets.US_ASCII));
        return "vapid t=" + jwt + "." + ENCODER.encodeToString(signer.sign()) + ",k=" + publicKey;
    }
}

