package com.app_theo_doi_suc_khoe.camera;

import com.app_theo_doi_suc_khoe.common.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.net.*;
import java.util.*;

/** Literal IPv4 only: no DNS rebinding; explicit camera IP allowlist, never whole LAN by default. */
@Component
public class CameraNetworkPolicy {
    private final Set<String> hosts;
    private final Set<String> ports;
    public CameraNetworkPolicy(@Value("${app.streaming.allowed-camera-ips:}") String hosts,
                               @Value("${app.streaming.allowed-camera-ports:554,8322}") String ports) {
        this.hosts = new HashSet<>(Arrays.asList(hosts.split(",")));
        this.ports = new HashSet<>(Arrays.asList(ports.split(",")));
    }
    public URI validate(String source) {
        try {
            URI u = URI.create(source);
            String h = u.getHost();
            if (h == null || !h.matches("(?:[0-9]{1,3}\\.){3}[0-9]{1,3}") || !hosts.contains(h)) throw new IllegalArgumentException();
            byte[] b = InetAddress.getByName(h).getAddress();
            int a = b[0]&255, c = b[1]&255;
            if (a == 0 || a == 127 || a >= 224 || (a == 169 && c == 254) || (a == 100 && c >= 64 && c <= 127)) throw new IllegalArgumentException();
            int port = u.getPort() < 0 ? ("rtsps".equals(u.getScheme()) ? 8322 : 554) : u.getPort();
            if (!ports.contains(Integer.toString(port)) || u.getRawUserInfo()!=null || u.getFragment()!=null
                    || !("rtsp".equals(u.getScheme()) || "rtsps".equals(u.getScheme()))) throw new IllegalArgumentException();
            return u;
        } catch (Exception e) { throw ApiException.badRequest("Camera source rejected by trusted-network policy."); }
    }
}
