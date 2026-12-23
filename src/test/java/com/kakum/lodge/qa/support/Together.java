package com.kakum.lodge.qa.support;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sends guest booking requests at the same moment.
 *
 * <p>Uses Java's own HTTP client, not REST Assured: REST Assured does so much work per request that the
 * requests reach the API one after another, and a broken lock goes unnoticed.
 */
public final class Together {

    /** Requests sent at once. */
    public static final int REQUESTS = 10;

    /** How often the race is repeated. One round alone can miss a broken lock. */
    public static final int ROUNDS = 30;

    private static final JsonMapper JSON = new JsonMapper();

    private Together() {}

    /** Sends {@link #REQUESTS} identical bookings at once, each with a key from {@code keys}. */
    public static List<HttpResponse<String>> book(long cabinId, Supplier<String> keys, Map<String, Object> body)
            throws Exception {
        URI uri = URI.create(ApiTest.BASE_URL + "/api/cabins/" + cabinId + "/bookings");
        String json = JSON.writeValueAsString(body);
        CyclicBarrier startLine = new CyclicBarrier(REQUESTS);

        try (HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
                ExecutorService pool = Executors.newFixedThreadPool(REQUESTS)) {
            List<Future<HttpResponse<String>>> pending = new ArrayList<>();
            for (int i = 0; i < REQUESTS; i++) {
                HttpRequest booking = HttpRequest.newBuilder(uri)
                        .timeout(Duration.ofSeconds(20))
                        .header("Content-Type", "application/json")
                        .header(Fixtures.IDEMPOTENCY_KEY, keys.get())
                        .POST(BodyPublishers.ofString(json))
                        .build();
                HttpRequest openConnection = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(20)).build();
                pending.add(pool.submit(() -> {
                    startLine.await(20, TimeUnit.SECONDS);
                    client.send(openConnection, BodyHandlers.discarding());
                    startLine.await(20, TimeUnit.SECONDS);
                    return client.send(booking, BodyHandlers.ofString());
                }));
            }
            List<HttpResponse<String>> responses = new ArrayList<>();
            for (Future<HttpResponse<String>> response : pending) {
                responses.add(response.get(60, TimeUnit.SECONDS));
            }
            return responses;
        }
    }
}
