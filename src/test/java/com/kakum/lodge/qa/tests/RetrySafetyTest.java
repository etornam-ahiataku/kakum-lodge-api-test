package com.kakum.lodge.qa.tests;

import static com.kakum.lodge.qa.support.Contract.conflict;
import static com.kakum.lodge.qa.support.Contract.json;
import static com.kakum.lodge.qa.support.Contract.notFound;
import static com.kakum.lodge.qa.support.Fixtures.IDEMPOTENCY_KEY;
import static com.kakum.lodge.qa.support.Fixtures.newKey;
import static com.kakum.lodge.qa.support.Payloads.guestBooking;
import static com.kakum.lodge.qa.support.Payloads.with;
import static io.restassured.http.ContentType.JSON;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;

import com.kakum.lodge.qa.support.ApiTest;
import com.kakum.lodge.qa.support.Together;
import io.qameta.allure.Description;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.restassured.response.Response;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@Epic("Guest app")
@Feature("Retry safety")
@DisplayName("Retry safety: a repeated request never makes a second booking")
class RetrySafetyTest extends ApiTest {

    private static final String BOOKINGS = "/api/cabins/{cabinId}/bookings";
    private static final String KEY_REUSED = "Idempotency-Key was already used for a different booking request";

    @Test
    @Severity(SeverityLevel.BLOCKER)
    @DisplayName("PROOF: retrying with the same key returns the same booking and creates no duplicate")
    @Description("The guest's app hears nothing back and sends the identical request again. "
            + "The guest must end up with one booking, not two.")
    void retryWithSameKeyCreatesNoDuplicate() {
        // given a guest whose booking succeeded
        long cabinId = fixtures.cabin();
        String key = newKey();
        Map<String, Object> request = guestBooking(D, D.plusDays(3));
        Response first = given().contentType(JSON).header(IDEMPOTENCY_KEY, key).body(request)
                .when().post(BOOKINGS, cabinId);
        first.then().spec(json(201, "guest-booking")).header("Idempotent-Replayed", equalTo("false"));
        int bookingId = first.path("id");

        // when the app sends the very same request again
        Response retry = given().contentType(JSON).header(IDEMPOTENCY_KEY, key).body(request)
                .when().post(BOOKINGS, cabinId);

        // then it gets the original answer, marked as a replay
        retry.then().spec(json(201, "guest-booking"))
                .header("Idempotent-Replayed", equalTo("true"))
                .header(IDEMPOTENCY_KEY, equalTo(key))
                .header("Location", equalTo(first.header("Location")))
                .body("", equalTo(first.jsonPath().getMap("")));

        // and the cabin holds exactly one booking, created exactly once
        given()
                .when().get(BOOKINGS, cabinId)
                .then().spec(json(200, "booking-list"))
                .body("id", contains(bookingId));
        given()
                .when().get("/api/bookings/{id}/history", bookingId)
                .then().spec(json(200, "booking-history"))
                .body("type", contains("CREATED"));
    }

    @Test
    @Severity(SeverityLevel.BLOCKER)
    @DisplayName("10 simultaneous requests with the same key create one booking")
    void simultaneousRetriesCreateOneBooking() throws Exception {
        long cabinId = fixtures.cabin();
        String key = newKey();

        List<Response> responses = Together.send(10, i -> fixtures.book(cabinId, key, guestBooking(D, D.plusDays(3))));

        assertThat(responses).extracting(Response::statusCode).containsOnly(201);
        assertThat(responses).extracting(r -> r.<Integer>path("id")).containsOnly(responses.get(0).<Integer>path("id"));
        assertThat(responses).extracting(r -> r.header("Idempotent-Replayed")).containsOnlyOnce("false");
        assertThat(fixtures.bookingIdsOf(cabinId)).hasSize(1);
    }

    @Test
    @Severity(SeverityLevel.CRITICAL)
    @DisplayName("A key reused with a different body is refused with 409, and nothing is created")
    void sameKeyWithADifferentBodyIsRefused() {
        long cabinId = fixtures.cabin();
        String key = newKey();
        int first = fixtures.book(cabinId, key, guestBooking(D, D.plusDays(3))).then().statusCode(201).extract().path("id");

        given().contentType(JSON).header(IDEMPOTENCY_KEY, key)
                .body(with(guestBooking(D.plusDays(10), D.plusDays(12)), "guests", 1))
                .when().post(BOOKINGS, cabinId)
                .then().spec(conflict(KEY_REUSED));

        assertThat(fixtures.bookingIdsOf(cabinId)).containsExactly((long) first);
    }

    @Test
    @Severity(SeverityLevel.CRITICAL)
    @DisplayName("A key reused for a different cabin is refused with 409, and nothing is created")
    void sameKeyForADifferentCabinIsRefused() {
        long otherCabin = fixtures.cabin();
        String key = newKey();
        fixtures.book(fixtures.cabin(), key, guestBooking(D, D.plusDays(3))).then().statusCode(201);

        given().contentType(JSON).header(IDEMPOTENCY_KEY, key).body(guestBooking(D, D.plusDays(3)))
                .when().post(BOOKINGS, otherCabin)
                .then().spec(conflict(KEY_REUSED));

        assertThat(fixtures.bookingIdsOf(otherCabin)).isEmpty();
    }

    @Test
    @Severity(SeverityLevel.CRITICAL)
    @DisplayName("Repeating a booking with a new key is still refused, so it is not a duplicate")
    void aNewKeyForTheSameStayIsRefused() {
        long cabinId = fixtures.cabin();
        long first = fixtures.guestBooking(cabinId, D, D.plusDays(3));

        given().contentType(JSON).header(IDEMPOTENCY_KEY, newKey()).body(guestBooking(D, D.plusDays(3)))
                .when().post(BOOKINGS, cabinId)
                .then().spec(conflict("Cabin " + cabinId + " is already booked"));

        assertThat(fixtures.bookingIdsOf(cabinId)).containsExactly(first);
    }

    @Test
    @DisplayName("A refused request is checked again when retried, so it succeeds once the dates are free")
    void aRefusedRequestIsNotRemembered() {
        long cabinId = fixtures.cabin();
        long blocker = fixtures.guestBooking(cabinId, D, D.plusDays(3));
        String key = newKey();
        fixtures.book(cabinId, key, guestBooking(D, D.plusDays(3))).then().statusCode(409);
        fixtures.cancelBooking(blocker);

        given().contentType(JSON).header(IDEMPOTENCY_KEY, key).body(guestBooking(D, D.plusDays(3)))
                .when().post(BOOKINGS, cabinId)
                .then().spec(json(201, "guest-booking"))
                .header("Idempotent-Replayed", equalTo("false"));
    }

    @Test
    @DisplayName("Retrying after the booking was cancelled replays the answer but does not bring it back")
    void aRetryDoesNotReviveACancelledBooking() {
        long cabinId = fixtures.cabin();
        String key = newKey();
        int id = fixtures.book(cabinId, key, guestBooking(D, D.plusDays(3))).then().statusCode(201).extract().path("id");
        fixtures.cancelBooking(id);

        given().contentType(JSON).header(IDEMPOTENCY_KEY, key).body(guestBooking(D, D.plusDays(3)))
                .when().post(BOOKINGS, cabinId)
                .then().spec(json(201, "guest-booking"))
                .header("Idempotent-Replayed", equalTo("true"))
                .body("id", equalTo(id));

        given()
                .when().get("/api/bookings/{id}", id)
                .then().spec(notFound("Booking " + id));
        assertThat(fixtures.bookingIdsOf(cabinId)).isEmpty();
    }
}
