package com.geomaster.core.rag;

import com.geomaster.core.onboarding.SiteReader;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;

/**
 * One guarded GET for the RAG crawler (artifacts REQ-3), with the same rules as the onboarding
 * {@link SiteReader}: http(s) only, no user info, hosts the caller allows, every resolved address
 * public ({@link SiteReader#isPublic}), redirects followed by hand and checked at each hop (at most
 * {@value #MAX_REDIRECTS}), a timeout and a size cap. Never throws: failures come back as a reason.
 */
public class GuardedFetcher {

    static final int MAX_REDIRECTS = 3;
    static final String USER_AGENT = "GEOMASTER-rag/1.0 (+https://geo-masterizer.com)";

    /** Resolves a host to its addresses (DNS in production). */
    @FunctionalInterface
    interface Resolver {
        InetAddress[] resolve(String host) throws UnknownHostException;
    }

    /**
     * {@code ok} means a 2xx response of an accepted type; {@code body} is then the first
     * {@code maxBytes} decoded as UTF-8. {@code reason} is a stable code otherwise
     * ({@code not_allowed}, {@code http_404}, {@code wrong_type}, {@code too_many_redirects}, {@code io_error}).
     */
    public record Result(boolean ok, URI finalUri, int status, String contentType, String body, String reason) {
        static Result failed(URI uri, int status, String reason) {
            return new Result(false, uri, status, "", "", reason);
        }
    }

    private final HttpClient client;
    private final Duration timeout;
    private final Resolver resolver;
    private final Predicate<InetAddress> allowedAddress;

    GuardedFetcher(HttpClient client, Duration timeout, Resolver resolver, Predicate<InetAddress> allowedAddress) {
        this.client = client;
        this.timeout = timeout;
        this.resolver = resolver;
        this.allowedAddress = allowedAddress;
    }

    public static GuardedFetcher http(Duration timeout) {
        HttpClient client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NEVER) // followed by hand, each hop checked
                .connectTimeout(timeout)
                .build();
        return new GuardedFetcher(client, timeout, InetAddress::getAllByName, SiteReader::isPublic);
    }

    /**
     * GET {@code start}. {@code hostAllowed} gets the lower-case host of every hop; {@code acceptType}
     * gets the lower-case {@code Content-Type} (empty when absent).
     */
    public Result fetch(URI start, Predicate<String> hostAllowed, Predicate<String> acceptType, int maxBytes) {
        URI uri = start;
        try {
            for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
                if (!allowed(uri, hostAllowed)) {
                    return Result.failed(uri, 0, "not_allowed");
                }
                HttpRequest request = HttpRequest.newBuilder(uri).timeout(timeout)
                        .header("User-Agent", USER_AGENT)
                        .GET().build();
                HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
                try (InputStream body = response.body()) {
                    int status = response.statusCode();
                    if (status / 100 == 3) {
                        var location = response.headers().firstValue("location");
                        if (location.isEmpty()) {
                            return Result.failed(uri, status, "http_" + status);
                        }
                        uri = uri.resolve(location.get());
                        continue;
                    }
                    if (status / 100 != 2) {
                        return Result.failed(uri, status, "http_" + status);
                    }
                    String type = response.headers().firstValue("content-type").orElse("").toLowerCase(Locale.ROOT);
                    if (!acceptType.test(type)) {
                        return Result.failed(uri, status, "wrong_type");
                    }
                    byte[] bytes = readWithin(body, maxBytes);
                    return bytes == null ? Result.failed(uri, status, "io_error")
                            : new Result(true, uri, status, type, new String(bytes, StandardCharsets.UTF_8), null);
                }
            }
            return Result.failed(uri, 0, "too_many_redirects");
        } catch (IOException | IllegalArgumentException e) {
            return Result.failed(uri, 0, "io_error");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Result.failed(uri, 0, "io_error");
        }
    }

    /** The request timeout ends with the headers; this one stops a body that stalls or drips. Null when it ran out. */
    private byte[] readWithin(InputStream body, int maxBytes) throws IOException {
        AtomicBoolean late = new AtomicBoolean();
        CompletableFuture<Void> watchdog = CompletableFuture.runAsync(() -> {
            late.set(true);
            try {
                body.close(); // wakes the blocked read
            } catch (IOException ignored) {
                // the read fails or ends either way
            }
        }, CompletableFuture.delayedExecutor(timeout.toMillis(), TimeUnit.MILLISECONDS));
        try {
            byte[] bytes = body.readNBytes(maxBytes);
            return late.get() ? null : bytes;
        } finally {
            watchdog.cancel(false);
        }
    }

    boolean allowed(URI uri, Predicate<String> hostAllowed) {
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        if (!(scheme.equals("https") || scheme.equals("http")) || uri.getUserInfo() != null
                || host.isEmpty() || !hostAllowed.test(host)) {
            return false;
        }
        try {
            InetAddress[] addresses = resolver.resolve(host);
            if (addresses.length == 0) {
                return false;
            }
            for (InetAddress a : addresses) {
                if (!allowedAddress.test(a)) {
                    return false;
                }
            }
            return true;
        } catch (UnknownHostException e) {
            return false;
        }
    }

    /** {@code host} is {@code domain} or one of its subdomains. */
    public static boolean onDomain(String host, String domain) {
        return host.equals(domain) || host.endsWith("." + domain);
    }
}
