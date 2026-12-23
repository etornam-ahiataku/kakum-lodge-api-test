package com.kakum.lodge.qa.tests;

import static com.kakum.lodge.qa.support.Contract.badRequest;
import static com.kakum.lodge.qa.support.Contract.json;
import static com.kakum.lodge.qa.support.Contract.notFound;
import static com.kakum.lodge.qa.support.Contract.unreadableValue;
import static com.kakum.lodge.qa.support.Payloads.frontDeskBooking;
import static com.kakum.lodge.qa.support.Payloads.with;
import static io.restassured.http.ContentType.JSON;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.emptyString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;

import com.kakum.lodge.qa.support.ApiTest;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.restassured.http.Method;
import io.restassured.response.Response;
import io.restassured.response.ValidatableResponse;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

@Epic("Front desk")
@Feature("Bookings")
@DisplayName("Front desk bookings")
class FrontDeskBookingApiTest extends ApiTest {

    // ---- happy path ----

    @Test
    @DisplayName("Creating a booking returns 201, the booking, and a Location that leads to it")
    void createsABooking() {
        long cabinId = fixtures.cabin();
        Map<String, Object> request = frontDeskBooking(cabinId, D, D.plusDays(2));

        Response created = given().contentType(JSON).body(request)
                .when().post("/api/bookings");

        ValidatableResponse response = created.then().spec(json(201, "booking"));
        int id = created.path("id");
        response.header("Location", equalTo(BASE_URL + "/api/bookings/" + id));
        assertIsTheBooking(response, id, request);

        assertIsTheBooking(given()
                .when().get(created.header("Location"))
                .then().spec(json(200, "booking")), id, request);
    }

    @Test
    @DisplayName("The list of bookings includes bookings of every cabin")
    void listsAllBookings() {
        long first = fixtures.frontDeskBooking(fixtures.cabin(), D, D.plusDays(2));
        long second = fixtures.frontDeskBooking(fixtures.cabin(), D, D.plusDays(2));

        given()
                .when().get("/api/bookings")
                .then().spec(json(200, "booking-list"))
                .body("id", hasItems((int) first, (int) second));
    }

    @Test
    @DisplayName("Filtering by cabin returns only that cabin's bookings")
    void listsTheBookingsOfOneCabin() {
        long cabinId = fixtures.cabin();
        long wanted = fixtures.frontDeskBooking(cabinId, D, D.plusDays(2));
        fixtures.frontDeskBooking(fixtures.cabin(), D, D.plusDays(2));

        given().queryParam("cabinId", cabinId)
                .when().get("/api/bookings")
                .then().spec(json(200, "booking-list"))
                .body("id", contains((int) wanted))
                .body("cabinId", contains((int) cabinId));
    }

    @Test
    @DisplayName("Filtering by a cabin that does not exist returns an empty list")
    void filteringByAnUnknownCabinIsEmpty() {
        given().queryParam("cabinId", UNKNOWN_ID)
                .when().get("/api/bookings")
                .then().spec(json(200, "booking-list"))
                .body("", hasSize(0));
    }

    @Test
    @DisplayName("Updating a booking returns the new values and keeps them")
    void updatesABooking() {
        long cabinId = fixtures.cabin();
        long id = fixtures.frontDeskBooking(cabinId, D, D.plusDays(2));
        Map<String, Object> change = with(with(with(frontDeskBooking(cabinId, D.plusDays(1), D.plusDays(5)),
                "guests", 4), "guestName", "Kofi Mensah"), "phone", "0201234567");

        assertIsTheBooking(given().contentType(JSON).body(change)
                .when().put("/api/bookings/{id}", id)
                .then().spec(json(200, "booking")), id, change);

        assertIsTheBooking(given()
                .when().get("/api/bookings/{id}", id)
                .then().spec(json(200, "booking")), id, change);
    }

    @Test
    @DisplayName("Cancelling a booking returns 204 with no body, and the booking is gone")
    void cancelsABooking() {
        long id = fixtures.frontDeskBooking(fixtures.cabin(), D, D.plusDays(2));

        given()
                .when().delete("/api/bookings/{id}", id)
                .then().statusCode(204)
                .body(emptyString());

        given()
                .when().get("/api/bookings/{id}", id)
                .then().spec(notFound("Booking " + id));
    }

    @Test
    @DisplayName("The front desk may overlap bookings (existing contract, allowed by design)")
    void frontDeskMayOverlapBookings() {
        long cabinId = fixtures.cabin();
        long first = fixtures.frontDeskBooking(cabinId, D, D.plusDays(3));

        int second = given().contentType(JSON).body(frontDeskBooking(cabinId, D.plusDays(1), D.plusDays(4)))
                .when().post("/api/bookings")
                .then().spec(json(201, "booking"))
                .extract().path("id");

        assertThat(fixtures.bookingIdsOf(cabinId)).containsExactly(first, (long) second);
    }

    // ---- invalid input ----

    @ParameterizedTest(quoteTextArguments = false, name = "{0} = {1} is refused: {2}")
    @CsvSource(nullValues = "null", value = {
            "cabinId,   null, must not be null",
            "checkIn,   null, must not be null",
            "checkOut,  null, must not be null",
            "guests,    0,    must be greater than or equal to 1",
            "guestName, ' ',  must not be blank",
            "phone,     '',   must not be blank"})
    @DisplayName("An invalid booking is refused with 400 naming the field, and nothing is created")
    void refusesAnInvalidField(String field, String value, String reason) {
        long cabinId = fixtures.cabin();
        Object sent = field.equals("guests") ? Integer.valueOf(value) : value;

        given().contentType(JSON).body(with(frontDeskBooking(cabinId, D, D.plusDays(2)), field, sent))
                .when().post("/api/bookings")
                .then().spec(badRequest(Map.of(field, reason)));

        assertThat(fixtures.bookingIdsOf(cabinId)).isEmpty();
    }

    @ParameterizedTest(quoteTextArguments = false, name = "check-out {0} day(s) after check-in")
    @ValueSource(ints = {0, -1})
    @DisplayName("Check-out on or before check-in is refused, and nothing is created")
    void refusesCheckOutNotAfterCheckIn(int nights) {
        long cabinId = fixtures.cabin();

        given().contentType(JSON).body(frontDeskBooking(cabinId, D, D.plusDays(nights)))
                .when().post("/api/bookings")
                .then().spec(badRequest(Map.of()))
                .body("message", equalTo("Check-out must be after check-in"));

        assertThat(fixtures.bookingIdsOf(cabinId)).isEmpty();
    }

    @Test
    @DisplayName("A date that is not a date is refused with 400 naming the field")
    void refusesAnUnreadableDate() {
        given().contentType(JSON).body(with(frontDeskBooking(fixtures.cabin(), D, D.plusDays(2)), "checkIn", "tomorrow"))
                .when().post("/api/bookings")
                .then().spec(unreadableValue("checkIn"));
    }

    @Test
    @DisplayName("Unreadable JSON is refused with 400")
    void refusesUnreadableJson() {
        given().contentType(JSON).body("{ not json")
                .when().post("/api/bookings")
                .then().spec(badRequest(Map.of()));
    }

    @Test
    @DisplayName("A cabin filter that is not a number is 400")
    void nonNumericCabinFilterIs400() {
        given().queryParam("cabinId", "abc")
                .when().get("/api/bookings")
                .then().spec(unreadableValue("cabinId"));
    }

    @Test
    @DisplayName("An invalid update is refused and leaves the booking unchanged")
    void anInvalidUpdateChangesNothing() {
        long cabinId = fixtures.cabin();
        long id = fixtures.frontDeskBooking(cabinId, D, D.plusDays(2));

        given().contentType(JSON).body(with(frontDeskBooking(cabinId, D, D.plusDays(9)), "guests", 0))
                .when().put("/api/bookings/{id}", id)
                .then().spec(badRequest(Map.of("guests", "must be greater than or equal to 1")));

        assertIsTheBooking(given()
                .when().get("/api/bookings/{id}", id)
                .then().spec(json(200, "booking")), id, frontDeskBooking(cabinId, D, D.plusDays(2)));
    }

    // ---- unknown cabin or booking, non-numeric ids ----

    @Test
    @DisplayName("Booking an unknown cabin is 404")
    void creatingForAnUnknownCabinIs404() {
        given().contentType(JSON).body(frontDeskBooking(UNKNOWN_ID, D, D.plusDays(2)))
                .when().post("/api/bookings")
                .then().spec(notFound("Cabin " + UNKNOWN_ID));
    }

    @Test
    @DisplayName("Moving a booking to an unknown cabin is 404")
    void updatingToAnUnknownCabinIs404() {
        long id = fixtures.frontDeskBooking(fixtures.cabin(), D, D.plusDays(2));

        given().contentType(JSON).body(frontDeskBooking(UNKNOWN_ID, D, D.plusDays(2)))
                .when().put("/api/bookings/{id}", id)
                .then().spec(notFound("Cabin " + UNKNOWN_ID));
    }

    @ParameterizedTest(quoteTextArguments = false, name = "{0}")
    @EnumSource(value = Method.class, names = {"GET", "PUT", "DELETE"})
    @DisplayName("An unknown booking is 404")
    void unknownBookingIs404(Method method) {
        long cabinId = fixtures.cabin();

        given().contentType(JSON).body(frontDeskBooking(cabinId, D, D.plusDays(2)))
                .when().request(method, "/api/bookings/{id}", UNKNOWN_ID)
                .then().spec(notFound("Booking " + UNKNOWN_ID));
    }

    @ParameterizedTest(quoteTextArguments = false, name = "{0}")
    @EnumSource(value = Method.class, names = {"GET", "PUT", "DELETE"})
    @DisplayName("A booking id that is not a number is 400")
    void nonNumericIdIs400(Method method) {
        long cabinId = fixtures.cabin();

        given().contentType(JSON).body(frontDeskBooking(cabinId, D, D.plusDays(2)))
                .when().request(method, "/api/bookings/{id}", "abc")
                .then().spec(unreadableValue("id"));
    }

    private static void assertIsTheBooking(ValidatableResponse response, long id, Map<String, Object> expected) {
        response.body("id", equalTo((int) id))
                .body("cabinId", equalTo(((Number) expected.get("cabinId")).intValue()))
                .body("checkIn", equalTo(expected.get("checkIn")))
                .body("checkOut", equalTo(expected.get("checkOut")))
                .body("guests", equalTo(expected.get("guests")))
                .body("guestName", equalTo(expected.get("guestName")))
                .body("phone", equalTo(expected.get("phone")));
    }
}
