package com.agileorganizer.chat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

@Service
public class ExternalChatWebhookService {

    private static final Logger log = LoggerFactory.getLogger(ExternalChatWebhookService.class);

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final boolean allowPrivateHosts;

    public ExternalChatWebhookService(
            ObjectMapper objectMapper,
            @Value("${app.webhooks.allow-private-hosts:false}") boolean allowPrivateHosts) {
        this.objectMapper = objectMapper;
        this.allowPrivateHosts = allowPrivateHosts;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    public void sendAsync(String webhookUrl, String text) {
        if (!isValidWebhookUrl(webhookUrl) || text == null || text.isBlank()) {
            return;
        }
        CompletableFuture.runAsync(() -> {
            try {
                sendSync(webhookUrl, text);
            } catch (Exception ex) {
                log.warn("Failed to deliver external chat webhook: {}", ex.getMessage());
            }
        });
    }

    public int sendSync(String webhookUrl, String text) throws Exception {
        if (!isValidWebhookUrl(webhookUrl)) {
            throw new IllegalArgumentException(
                    allowPrivateHosts
                            ? "URL de webhook inválida."
                            : "URL de webhook inválida. Debe usar https:// y apuntar a un host público.");
        }
        String body = objectMapper.writeValueAsString(Map.of("text", text));
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(webhookUrl.trim()))
                .timeout(Duration.ofSeconds(4))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        return response.statusCode();
    }

    public boolean isValidWebhookUrl(String url) {
        if (url == null || url.isBlank()) return false;
        URI uri;
        try {
            uri = URI.create(url.trim());
        } catch (IllegalArgumentException ex) {
            return false;
        }
        String scheme = uri.getScheme();
        if (scheme == null) return false;
        String lowerScheme = scheme.toLowerCase();
        boolean allowedScheme = "https".equals(lowerScheme) || (allowPrivateHosts && "http".equals(lowerScheme));
        if (!allowedScheme) return false;

        String host = uri.getHost();
        if (host == null || host.isBlank()) return false;

        if (allowPrivateHosts) {
            return true;
        }

        try {
            InetAddress[] addresses = InetAddress.getAllByName(host);
            if (addresses.length == 0) return false;
            for (InetAddress addr : addresses) {
                if (isBlockedAddress(addr)) {
                    return false;
                }
            }
            return true;
        } catch (Exception ex) {
            return false;
        }
    }

    private boolean isBlockedAddress(InetAddress addr) {
        if (addr.isAnyLocalAddress()
                || addr.isLoopbackAddress()
                || addr.isSiteLocalAddress()
                || addr.isLinkLocalAddress()
                || addr.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = addr.getAddress();
        if (bytes.length == 4) {
            return isBlockedIpv4Bytes(bytes);
        }
        if (addr instanceof Inet6Address && bytes.length == 16) {
            // IPv4-mapped IPv6 (::ffff:a.b.c.d)
            if (isIpv4MappedIpv6(bytes)) {
                byte[] v4 = new byte[]{bytes[12], bytes[13], bytes[14], bytes[15]};
                return isBlockedIpv4Bytes(v4);
            }
            // Unique local addresses fc00::/7
            if ((bytes[0] & 0xFE) == 0xFC) {
                return true;
            }
            // Link-local fe80::/10
            if ((bytes[0] & 0xFF) == 0xFE && (bytes[1] & 0xC0) == 0x80) {
                return true;
            }
        }
        return false;
    }

    private boolean isIpv4MappedIpv6(byte[] bytes) {
        for (int i = 0; i < 10; i++) {
            if (bytes[i] != 0) return false;
        }
        return (bytes[10] & 0xFF) == 0xFF && (bytes[11] & 0xFF) == 0xFF;
    }

    private boolean isBlockedIpv4Bytes(byte[] b) {
        int a = b[0] & 0xFF;
        int c = b[1] & 0xFF;
        return a == 0                              // 0.0.0.0/8
                || a == 10                         // 10.0.0.0/8
                || (a == 100 && (c & 0xC0) == 64)  // 100.64.0.0/10 (CGNAT)
                || a == 127                        // 127.0.0.0/8
                || (a == 169 && c == 254)          // 169.254.0.0/16 (link-local / cloud metadata)
                || (a == 172 && c >= 16 && c <= 31)// 172.16.0.0/12
                || (a == 192 && c == 168)          // 192.168.0.0/16
                || a >= 224;                       // 224.0.0.0/4 multicast & 240.0.0.0/4 reserved
    }
}
