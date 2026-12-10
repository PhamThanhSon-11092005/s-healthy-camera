package com.app_theo_doi_suc_khoe.monitor;

import com.app_theo_doi_suc_khoe.common.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.util.MultiValueMap;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.*;

@Component
class TwilioVoice implements VoiceProvider {
    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    @Value("${app.monitor.twilio.account:}") private String account;
    @Value("${app.monitor.twilio.key-id:}") private String keyId;
    @Value("${app.monitor.twilio.key-secret:}") private String keySecret;
    @Value("${app.monitor.twilio.auth-token:}") private String authToken;
    @Value("${app.monitor.twilio.from:}") private String from;
    @Value("${app.monitor.twilio.callback-origin:}") private String origin;
    @Value("${app.monitor.twilio.event-types:FALL}") private String eventTypes;

    TwilioVoice(ObjectMapper json) { this.json = json; }

    record Submission(String sid, boolean rejected) {}
    enum Callback { DIGIT, STATUS }

    @Override public String name() { return "twilio"; }
    @Override public String initialState() { return "QUEUED"; }

    @Override public boolean configured() {
        if (!account.matches("AC[0-9a-fA-F]{32}") || !keyId.matches("SK[0-9a-fA-F]{32}") || keySecret.isBlank()
                || authToken.length() < 16 || !from.matches("\\+[1-9][0-9]{7,14}")) return false;
        try {
            URI uri = URI.create(origin);
            return "https".equals(uri.getScheme()) && uri.getHost() != null && uri.getRawUserInfo() == null
                    && uri.getRawPath().isEmpty() && uri.getRawQuery() == null && uri.getRawFragment() == null;
        } catch (RuntimeException error) {
            return false;
        }
    }

    @Override public boolean allows(String kind) {
        return Arrays.stream(eventTypes.split(",")).map(String::strip).anyMatch(kind::equals);
    }

    Submission create(UUID id, String destination, String message) throws IOException, InterruptedException {
        Map<String, String> form = Map.of("To", destination, "From", from, "Timeout", "20",
                "Twiml", twiml(id, message), "StatusCallback", url(id, Callback.STATUS),
                "StatusCallbackMethod", "POST", "StatusCallbackEvent", "completed");
        String body = form.entrySet().stream().map(pair -> encode(pair.getKey()) + "=" + encode(pair.getValue()))
                .collect(java.util.stream.Collectors.joining("&"));
        String credentials = Base64.getEncoder().encodeToString((keyId + ":" + keySecret).getBytes(StandardCharsets.UTF_8));
        var request = HttpRequest.newBuilder(URI.create("https://api.twilio.com/2010-04-01/Accounts/" + account + "/Calls.json"))
                .timeout(Duration.ofSeconds(9)).header("Authorization", "Basic " + credentials)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
        try (var stream = response.body()) {
            if (response.statusCode() >= 400 && response.statusCode() < 500) return new Submission(null, true);
            if (response.statusCode() != 201) return new Submission(null, false);
            byte[] data = stream.readNBytes(32_769);
            if (data.length > 32_768) return new Submission(null, false);
            String sid = json.readTree(data).path("sid").asText();
            return new Submission(validSid(sid) ? sid : null, false);
        }
    }

    void verify(UUID id, Callback type, MultiValueMap<String, String> form, String signature) {
        if (!configured() || !account.equals(form.getFirst("AccountSid")) || !validSid(form.getFirst("CallSid"))
                || signature == null || signature.length() > 64) throw unauthorized();
        StringBuilder canonical = new StringBuilder(url(id, type));
        new TreeMap<>(form).forEach((name, values) -> new TreeSet<>(values).forEach(value -> canonical.append(name).append(value)));
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(authToken.getBytes(StandardCharsets.UTF_8), mac.getAlgorithm()));
            byte[] expected = mac.doFinal(canonical.toString().getBytes(StandardCharsets.UTF_8));
            if (!MessageDigest.isEqual(expected, Base64.getDecoder().decode(signature))) throw unauthorized();
        } catch (GeneralSecurityException | IllegalArgumentException error) {
            throw unauthorized();
        }
    }

    String twiml(UUID id, String message) {
        return "<Response><Gather input=\"dtmf\" numDigits=\"1\" timeout=\"10\" method=\"POST\" action=\""
                + xml(url(id, Callback.DIGIT)) + "\"><Say voice=\"Google.vi-VN-Standard-A\" language=\"vi-VN\">"
                + xml(message) + "</Say></Gather><Hangup/></Response>";
    }

    private String url(UUID id, Callback type) {
        return origin + "/api/internal/monitor/twilio/" + id + "/" + type.name().toLowerCase(Locale.ROOT);
    }

    private static String xml(String value) {
        return value.replaceAll("[\\p{Cntrl}]", " ").replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;");
    }

    private static boolean validSid(String sid) { return sid != null && sid.matches("CA[0-9a-fA-F]{32}"); }
    private static String encode(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }
    private static ApiException unauthorized() { return new ApiException(HttpStatus.UNAUTHORIZED, "Invalid voice provider signature."); }
}

