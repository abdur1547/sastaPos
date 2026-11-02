package com.sastapos.sasta_pos.fbr;

import java.time.Duration;

/**
 * Dedicated backend transport port for isolated HTTPS calls to FBR.
 * Single bounded attempt, no HTTP-library retries or desktop fallback.
 */
public interface FbrTransport {

    record TransportResult(
            int statusCode,
            String responseBody,
            String responseHeaders,
            String transportCertainty,
            String errorCode,
            String errorDetail
    ) {
    }

    TransportResult post(String targetUrl, String bearerToken, String requestBody, Duration timeout);

}

