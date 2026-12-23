package com.agileorganizer.chat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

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

    public ExternalChatWebhookService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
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
            throw new IllegalArgumentException("URL de webhook inválida. Debe empezar por https:// o http://");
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
        String trimmed = url.trim().toLowerCase();
        return trimmed.startsWith("https://") || trimmed.startsWith("http://");
    }
}
