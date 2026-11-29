package com.geomaster.core.providers.gemini;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;

/**
 * Turns a Gemini grounding redirect ({@code https://vertexaisearch.cloud.google.com/grounding-api-redirect/…})
 * into the source URL it points to. Any other URL, and any failure, returns the input unchanged: a citation
 * is never dropped because the redirect could not be read.
 */
@FunctionalInterface
public interface RedirectResolver {

    String resolve(String url);

    /** Leaves every URL as it is (tests, or when resolution is not wanted). */
    RedirectResolver IDENTITY = url -> url;

    /** One request per redirect, without following it: only the {@code Location} header is read. */
    static RedirectResolver http(Duration timeout) {
        HttpClient client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(timeout)
                .build();
        return url -> {
            if (!isGroundingRedirect(url)) {
                return url;
            }
            try {
                HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(timeout).GET().build();
                HttpResponse<Void> response = client.send(request, HttpResponse.BodyHandlers.discarding());
                if (response.statusCode() / 100 != 3) {
                    return url;
                }
                return response.headers().firstValue("location")
                        .filter(RedirectResolver::isHttpUrl)
                        .orElse(url);
            } catch (IOException | IllegalArgumentException e) {
                return url;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return url;
            }
        };
    }

    static boolean isGroundingRedirect(String url) {
        try {
            URI uri = URI.create(url);
            return "https".equalsIgnoreCase(uri.getScheme())
                    && "vertexaisearch.cloud.google.com".equalsIgnoreCase(uri.getHost())
                    && uri.getPath() != null && uri.getPath().startsWith("/grounding-api-redirect/");
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static boolean isHttpUrl(String location) {
        String lower = location.toLowerCase(Locale.ROOT);
        return lower.startsWith("https://") || lower.startsWith("http://");
    }
}
