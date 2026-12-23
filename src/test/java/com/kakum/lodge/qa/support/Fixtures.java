package com.kakum.lodge.qa.support;

import static io.restassured.http.ContentType.JSON;

import io.restassured.response.Response;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Sets up test data through the public API, and removes it again. */
public class Fixtures {

    public static final String IDEMPOTENCY_KEY = "Idempotency-Key";

    private final List<Long> cabins = new ArrayList<>();

    /** A new cabin that sleeps 4 at 900.00 a night, used by this test only. */
    public long cabin() {
        return cabin("QA Cabin " + UUID.randomUUID(), 4, "900.00");
    }

    public long cabin(String name, int sleeps, String nightlyRate) {
        long id = ApiTest.given().contentType(JSON).body(Payloads.cabin(name, sleeps, nightlyRate))
                .post("/api/cabins")
                .then().statusCode(201)
                .extract().jsonPath().getLong("id");
        return track(id);
    }

    /** Registers a cabin the test created itself, so it is removed afterwards. */
    public long track(long cabinId) {
        cabins.add(cabinId);
        return cabinId;
    }

    public long frontDeskBooking(long cabinId, LocalDate checkIn, LocalDate checkOut) {
        return ApiTest.given().contentType(JSON).body(Payloads.frontDeskBooking(cabinId, checkIn, checkOut))
                .post("/api/bookings")
                .then().statusCode(201)
                .extract().jsonPath().getLong("id");
    }

    public long guestBooking(long cabinId, LocalDate checkIn, LocalDate checkOut) {
        return book(cabinId, newKey(), Payloads.guestBooking(checkIn, checkOut))
                .then().statusCode(201)
                .extract().jsonPath().getLong("id");
    }

    /** Sends a guest booking request and returns whatever came back. */
    public Response book(long cabinId, String key, Map<String, Object> body) {
        return ApiTest.given().contentType(JSON).header(IDEMPOTENCY_KEY, key).body(body)
                .post("/api/cabins/{cabinId}/bookings", cabinId);
    }

    public void cancelBooking(long bookingId) {
        ApiTest.given().delete("/api/bookings/{id}", bookingId).then().statusCode(204);
    }

    /** Ids of the bookings a cabin holds right now. */
    public List<Long> bookingIdsOf(long cabinId) {
        return ApiTest.given().get("/api/cabins/{cabinId}/bookings", cabinId)
                .then().statusCode(200)
                .extract().jsonPath().getList("id", Long.class);
    }

    public static String newKey() {
        return UUID.randomUUID().toString();
    }

    void cleanUp() {
        for (long cabinId : cabins) {
            Response bookings = ApiTest.given().queryParam("cabinId", cabinId).get("/api/bookings");
            bookings.jsonPath().getList("id", Long.class).forEach(this::cancelBooking);
            ApiTest.given().delete("/api/cabins/{id}", cabinId); // 404 is fine: the test may have deleted it
        }
    }
}
