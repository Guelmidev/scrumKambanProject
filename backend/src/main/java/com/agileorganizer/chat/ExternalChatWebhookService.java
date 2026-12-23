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
        if (addr instanceof Inet6Address) {
            byte[] bytes = addr.getAddress();
            // Unique local addresses fc00::/7
            if (bytes.length == 16 && (bytes[0] & 0xFE) == 0xFC) {
                return true;
            }
        }
        return false;
    }
}
