package com.app_theo_doi_suc_khoe.camera;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;

public final class MonitorRtsp {
    public static final String USER = "shealthy-monitor";
    public static final String PATHS = "~^camera-[0-9a-f-]{36}$";

    private MonitorRtsp() {}

    public static String readerPassword(String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal("shealthy-rtsp-reader-v1".getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException("Cannot create the internal RTSP reader credential.", failure);
        }
    }
}
