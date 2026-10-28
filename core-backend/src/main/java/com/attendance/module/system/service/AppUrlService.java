package com.attendance.module.system.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.URI;
import java.time.Duration;
import java.util.Enumeration;

import org.springframework.beans.factory.annotation.Value;

@Service
public class AppUrlService {

    @Value("${attendance.app.base-url:}")
    private String explicitBaseUrl;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofMillis(800))
            .build();

    public String resolveBaseUrl(HttpServletRequest request) {
        if (hasText(explicitBaseUrl)) {
            return trimTrailingSlash(explicitBaseUrl);
        }

        if (request == null) {
            return null;
        }

        String origin = request.getHeader("Origin");
        if (hasText(origin)) {
            return makeReachableFromPhone(trimTrailingSlash(origin));
        }

        String forwardedProto = request.getHeader("X-Forwarded-Proto");
        String forwardedHost = request.getHeader("X-Forwarded-Host");
        if (hasText(forwardedHost)) {
            String proto = hasText(forwardedProto) ? firstHeaderValue(forwardedProto) : request.getScheme();
            return makeReachableFromPhone(trimTrailingSlash(proto + "://" + firstHeaderValue(forwardedHost)));
        }

        String host = request.getHeader("Host");
        if (!hasText(host)) {
            host = request.getServerName() + ":" + request.getServerPort();
        }
        return makeReachableFromPhone(trimTrailingSlash(request.getScheme() + "://" + host));
    }

    private String firstHeaderValue(String value) {
        return value.split(",")[0].trim();
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private String trimTrailingSlash(String value) {
        return value.replaceAll("/+$", "");
    }

    private String makeReachableFromPhone(String baseUrl) {
        try {
            URI uri = URI.create(baseUrl);
            String host = uri.getHost();

            if (!isLocalhost(host) && !isPrivateIpv4(host)) {
                return baseUrl;
            }

            String ngrokUrl = findNgrokPublicUrl();
            if (hasText(ngrokUrl)) {
                return ngrokUrl;
            }

            if (!isLocalhost(host)) {
                return baseUrl;
            }

            String lanAddress = findLanIpv4Address();
            if (!hasText(lanAddress)) {
                return baseUrl;
            }

            int port = uri.getPort();
            String authority = port > 0 ? lanAddress + ":" + port : lanAddress;
            return new URI(uri.getScheme(), authority, uri.getPath(), uri.getQuery(), uri.getFragment()).toString();
        } catch (Exception e) {
            return baseUrl;
        }
    }

    private boolean isLocalhost(String host) {
        return "localhost".equalsIgnoreCase(host)
                || "127.0.0.1".equals(host)
                || "::1".equals(host)
                || "0:0:0:0:0:0:0:1".equals(host);
    }

    private boolean isPrivateIpv4(String host) {
        try {
            InetAddress address = InetAddress.getByName(host);
            return address instanceof Inet4Address && address.isSiteLocalAddress();
        } catch (Exception e) {
            return false;
        }
    }

    private String findNgrokPublicUrl() {
        String[] ngrokEndpoints = {
            "http://127.0.0.1:4040/api/tunnels",
            "http://host.docker.internal:4040/api/tunnels"
        };
        
        for (String endpoint : ngrokEndpoints) {
            try {
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(endpoint))
                        .timeout(Duration.ofMillis(1200))
                        .GET()
                        .build();
                HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
                
                if (response.statusCode() >= 200 && response.statusCode() < 300) {
                    JsonNode tunnels = objectMapper.readTree(response.body()).path("tunnels");
                    if (tunnels.isArray()) {
                        String fallbackUrl = null;
                        for (JsonNode tunnel : tunnels) {
                            String publicUrl = tunnel.path("public_url").asText(null);
                            if (!hasText(publicUrl)) {
                                continue;
                            }
                            String normalizedUrl = trimTrailingSlash(publicUrl);
                            if (normalizedUrl.startsWith("https://")) {
                                return normalizedUrl;
                            }
                            if (fallbackUrl == null) {
                                fallbackUrl = normalizedUrl;
                            }
                        }
                        if (fallbackUrl != null) return fallbackUrl;
                    }
                }
            } catch (Exception e) {
                // Ignore and try next endpoint
            }
        }
        return null;
    }

    private String findLanIpv4Address() {
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces.hasMoreElements()) {
                NetworkInterface networkInterface = interfaces.nextElement();
                if (!networkInterface.isUp() || networkInterface.isLoopback() || networkInterface.isVirtual()) {
                    continue;
                }

                Enumeration<InetAddress> addresses = networkInterface.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress address = addresses.nextElement();
                    if (address instanceof Inet4Address && address.isSiteLocalAddress()) {
                        return address.getHostAddress();
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }
}
