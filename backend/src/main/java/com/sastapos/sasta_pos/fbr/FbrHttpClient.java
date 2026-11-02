package com.sastapos.sasta_pos.fbr;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Production implementation of FbrTransport using standard Java HttpClient.
 * HTTPS only, bounded timeouts, strictly zero client-level automatic retries.
 */
@Component
@Slf4j
public class FbrHttpClient implements FbrTransport {

    private final HttpClient httpClient;

    public FbrHttpClient() {
        this.httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    @Override
    public TransportResult post(final String targetUrl, final String bearerToken, final String requestBody, final Duration timeout) {
        final Duration requestTimeout = timeout != null ? timeout : Duration.ofSeconds(10);

        try {
            final HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(targetUrl))
                    .timeout(requestTimeout)
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody, StandardCharsets.UTF_8));

            if (bearerToken != null && !bearerToken.isBlank()) {
                reqBuilder.header("Authorization", "Bearer " + bearerToken.trim());
            }

            final HttpRequest request = reqBuilder.build();
            log.info("Executing bounded FBR HTTP POST to {}", targetUrl);

            final HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

            final String sanitizedHeaders = response.headers().map().entrySet().stream()
                    .map(e -> e.getKey() + ": " + String.join(", ", e.getValue()))
                    .collect(Collectors.joining("; "));

            return new TransportResult(
                    response.statusCode(),
                    response.body(),
                    sanitizedHeaders,
                    "RESPONSE_RECEIVED",
                    null,
                    null
            );

        } catch (final HttpConnectTimeoutException e) {
            log.warn("FBR connection timed out before write to {}: {}", targetUrl, e.getMessage());
            return new TransportResult(
                    0,
                    null,
                    null,
                    "NOT_SENT",
                    "CONNECT_TIMEOUT",
                    "Connection to FBR gateway timed out: " + e.getMessage()
            );

        } catch (final HttpTimeoutException | SocketTimeoutException e) {
            log.warn("FBR read/response timed out after sending to {}: {}", targetUrl, e.getMessage());
            return new TransportResult(
                    0,
                    null,
                    null,
                    "DELIVERY_UNKNOWN",
                    "READ_TIMEOUT",
                    "FBR gateway timed out while waiting for response: " + e.getMessage()
            );

        } catch (final IOException e) {
            log.warn("FBR I/O failure during POST to {}: {}", targetUrl, e.getMessage());
            return new TransportResult(
                    0,
                    null,
                    null,
                    "DELIVERY_UNKNOWN",
                    "IO_ERROR",
                    "I/O error during FBR communication: " + e.getMessage()
            );

        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("FBR HTTP POST interrupted: {}", e.getMessage());
            return new TransportResult(
                    0,
                    null,
                    null,
                    "DELIVERY_UNKNOWN",
                    "INTERRUPTED",
                    "HTTP call was interrupted"
            );

        } catch (final Exception e) {
            log.error("Unexpected error executing FBR HTTP POST to {}: {}", targetUrl, e.getMessage(), e);
            return new TransportResult(
                    0,
                    null,
                    null,
                    "DELIVERY_UNKNOWN",
                    "UNEXPECTED_ERROR",
                    e.getMessage()
            );
        }
    }

}

