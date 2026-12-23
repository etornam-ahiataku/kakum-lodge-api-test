package com.kakum.lodge.qa.tests;

import static com.kakum.lodge.qa.support.Contract.badRequest;
import static com.kakum.lodge.qa.support.Contract.json;
import static com.kakum.lodge.qa.support.Contract.money;
import static com.kakum.lodge.qa.support.Contract.notFound;
import static com.kakum.lodge.qa.support.Contract.unreadableValue;
import static com.kakum.lodge.qa.support.Fixtures.IDEMPOTENCY_KEY;
import static com.kakum.lodge.qa.support.Fixtures.newKey;
import static com.kakum.lodge.qa.support.Payloads.guestBooking;
import static com.kakum.lodge.qa.support.Payloads.with;
import static io.restassured.http.ContentType.JSON;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.everyItem;

import com.kakum.lodge.qa.support.ApiTest;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.restassured.response.Response;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@Epic("Guest app")
@Feature("Booking a cabin")
@DisplayName("Guest bookings")
class GuestBookingApiTest extends ApiTest {

    private static final String BOOKINGS = "/api/cabins/{cabinId}/bookings";
    private static final String KEY_RULE =
            "must be 8-64 characters of letters, digits, '-' or '_' (a UUID is recommended)";

    // ---- happy path ----

    @Test
    @DisplayName("Booking a cabin returns 201 with the priced booking and its headers")
    void booksACabin() {
        long cabinId = fixtures.cabin("Riverside QA", 4, "900.00");
        String key = newKey();

        Response booked = given().contentType(JSON).header(IDEMPOTENCY_KEY, key).body(guestBooking(D, D.plusDays(3)))
                .when().post(BOOKINGS, cabinId);

        booked.then().spec(json(201, "guest-booking"))
                .header("Location", equalTo(BASE_URL + "/api/bookings/" + booked.path("id")))
                .header(IDEMPOTENCY_KEY, equalTo(key))
                .header("Idempotent-Replayed", equalTo("false"))
                .body("cabinId", equalTo((int) cabinId))
                .body("cabinName", equalTo("Riverside QA"))
                .body("checkIn", equalTo(D.toString()))
                .body("checkOut", equalTo(D.plusDays(3).toString()))
                .body("nights", equalTo(3))
                .body("guests", equalTo(3))
                .body("guestName", equalTo("Nana Asante"))
                .body("phone", equalTo("0277001122"))
                .body("priceBreakdown.night", contains(
                        D.toString(), D.plusDays(1).toString(), D.plusDays(2).toString()))
                .body("priceBreakdown.rate", everyItem(money("900.00")))
                .body("totalPrice", money("2700.00"));
    }

    @Test
    @DisplayName("A guest booking can be fetched at its Location and is listed under its cabin")
    void theBookingIsVisibleAfterwards() {
        long cabinId = fixtures.cabin();
        Response booked = fixtures.book(cabinId, newKey(), guestBooking(D, D.plusDays(3)));
        int id = booked.then().statusCode(201).extract().path("id");

        given()
                .when().get(booked.header("Location"))
                .then().spec(json(200, "booking"))
                .body("id", equalTo(id))
                .body("cabinId", equalTo((int) cabinId))
                .body("checkIn", equalTo(D.toString()))
                .body("checkOut", equalTo(D.plusDays(3).toString()))
                .body("guests", equalTo(3))
                .body("guestName", equalTo("Nana Asante"))
                .body("phone", equalTo("0277001122"));

        given()
                .when().get(BOOKINGS, cabinId)
                .then().spec(json(200, "booking-list"))
                .body("id", contains(id))
                .body("cabinId", contains((int) cabinId))
                .body("guestName", contains("Nana Asante"));
    }

    // ---- boundaries ----

    @Test
    @DisplayName("A cabin can be booked for exactly as many guests as it sleeps")
    void acceptsAFullCabin() {
        long cabinId = fixtures.cabin("Snug", 4, "900.00");

        given().contentType(JSON).header(IDEMPOTENCY_KEY, newKey())
                .body(with(guestBooking(D, D.plusDays(1)), "guests", 4))
                .when().post(BOOKINGS, cabinId)
                .then().spec(json(201, "guest-booking"))
                .body("guests", equalTo(4));
    }

    @Test
    @DisplayName("One guest more than the cabin sleeps is refused with 400 on guests")
    void refusesOneGuestTooMany() {
        long cabinId = fixtures.cabin("Snug", 4, "900.00");

        given().contentType(JSON).header(IDEMPOTENCY_KEY, newKey())
                .body(with(guestBooking(D, D.plusDays(1)), "guests", 5))
                .when().post(BOOKINGS, cabinId)
                .then().spec(badRequest(Map.of("guests", "Snug sleeps at most 4")));

        assertThat(fixtures.bookingIdsOf(cabinId)).isEmpty();
    }

    @Test
    @DisplayName("A guest name of 100 characters is accepted")
    void acceptsTheLongestName() {
        String name = "N".repeat(100);

        given().contentType(JSON).header(IDEMPOTENCY_KEY, newKey())
                .body(with(guestBooking(D, D.plusDays(1)), "guestName", name))
                .when().post(BOOKINGS, fixtures.cabin())
                .then().spec(json(201, "guest-booking"))
                .body("guestName", equalTo(name));
    }

    @ParameterizedTest(quoteTextArguments = false, name = "{0} characters")
    @ValueSource(ints = {8, 64})
    @DisplayName("The shortest and longest allowed Idempotency-Key are accepted")
    void acceptsBoundaryKeys(int length) {
        String key = (newKey() + newKey()).substring(0, length);

        given().contentType(JSON).header(IDEMPOTENCY_KEY, key).body(guestBooking(D, D.plusDays(1)))
                .when().post(BOOKINGS, fixtures.cabin())
                .then().spec(json(201, "guest-booking"))
                .header(IDEMPOTENCY_KEY, equalTo(key));
    }

    // ---- invalid input ----

    @ParameterizedTest(quoteTextArguments = false, name = "{0} = {1} is refused: {2}")
    @CsvSource(nullValues = "null", value = {
            "checkIn,   null,         must not be null",
            "checkOut,  null,         must not be null",
            "guests,    null,         must not be null",
            "guests,    0,            must be greater than or equal to 1",
            "guestName, ' ',          must not be blank",
            "guestName, null,         must not be blank",
            "phone,     null,         must not be blank",
            "phone,     12345678,     'must be 9 to 15 digits, optionally starting with +'",
            "phone,     024-667-7889, 'must be 9 to 15 digits, optionally starting with +'"})
    @DisplayName("An invalid booking is refused with 400 naming the field, and nothing is created")
    void refusesAnInvalidField(String field, String value, String reason) {
        long cabinId = fixtures.cabin();
        Object sent = field.equals("guests") && value != null ? Integer.valueOf(value) : value;

        given().contentType(JSON).header(IDEMPOTENCY_KEY, newKey())
                .body(with(guestBooking(D, D.plusDays(3)), field, sent))
                .when().post(BOOKINGS, cabinId)
                .then().spec(badRequest(Map.of(field, reason)));

        assertThat(fixtures.bookingIdsOf(cabinId)).isEmpty();
    }

    @Test
    @DisplayName("A guest name of 101 characters is refused with 400")
    void refusesATooLongName() {
        given().contentType(JSON).header(IDEMPOTENCY_KEY, newKey())
                .body(with(guestBooking(D, D.plusDays(1)), "guestName", "N".repeat(101)))
                .when().post(BOOKINGS, fixtures.cabin())
                .then().spec(badRequest(Map.of("guestName", "size must be between 0 and 100")));
    }

    @ParameterizedTest(quoteTextArguments = false, name = "check-out {0} day(s) after check-in")
    @ValueSource(ints = {0, -1})
    @DisplayName("Check-out on or before check-in is refused with 400 on checkOut")
    void refusesCheckOutNotAfterCheckIn(int nights) {
        given().contentType(JSON).header(IDEMPOTENCY_KEY, newKey()).body(guestBooking(D, D.plusDays(nights)))
                .when().post(BOOKINGS, fixtures.cabin())
                .then().spec(badRequest(Map.of("checkOut", "must be after checkIn")));
    }

    @Test
    @DisplayName("A check-in in the past is refused with 400 on checkIn")
    void refusesAPastCheckIn() {
        given().contentType(JSON).header(IDEMPOTENCY_KEY, newKey())
                .body(guestBooking(D.minusDays(62), D.minusDays(59)))
                .when().post(BOOKINGS, fixtures.cabin())
                .then().spec(badRequest(Map.of("checkIn", "must be a date in the present or in the future")));
    }

    @Test
    @DisplayName("A missing Idempotency-Key is refused with 400, and nothing is created")
    void refusesAMissingKey() {
        long cabinId = fixtures.cabin();

        given().contentType(JSON).body(guestBooking(D, D.plusDays(3)))
                .when().post(BOOKINGS, cabinId)
                .then().spec(badRequest(Map.of(IDEMPOTENCY_KEY, "is required")));

        assertThat(fixtures.bookingIdsOf(cabinId)).isEmpty();
    }

    @ParameterizedTest(quoteTextArguments = false, name = "\"{0}\"")
    @ValueSource(strings = {
            "short-7",
            "a-key-of-65-characters-is-one-more-than-the-contract-allows-12345",
            "has spaces in it",
            "illegal$character"})
    @DisplayName("A malformed Idempotency-Key is refused with 400, and nothing is created")
    void refusesAMalformedKey(String key) {
        long cabinId = fixtures.cabin();

        given().contentType(JSON).header(IDEMPOTENCY_KEY, key).body(guestBooking(D, D.plusDays(3)))
                .when().post(BOOKINGS, cabinId)
                .then().spec(badRequest(Map.of(IDEMPOTENCY_KEY, KEY_RULE)));

        assertThat(fixtures.bookingIdsOf(cabinId)).isEmpty();
    }

    @Test
    @DisplayName("Unreadable JSON is refused with 400")
    void refusesUnreadableJson() {
        given().contentType(JSON).header(IDEMPOTENCY_KEY, newKey()).body("{ not json")
                .when().post(BOOKINGS, fixtures.cabin())
                .then().spec(badRequest(Map.of()));
    }

    // ---- unknown and non-numeric cabin ----

    @Test
    @DisplayName("Booking an unknown cabin is 404")
    void bookingAnUnknownCabinIs404() {
        given().contentType(JSON).header(IDEMPOTENCY_KEY, newKey()).body(guestBooking(D, D.plusDays(3)))
                .when().post(BOOKINGS, UNKNOWN_ID)
                .then().spec(notFound("Cabin " + UNKNOWN_ID));
    }

    @Test
    @DisplayName("Listing the bookings of an unknown cabin is 404")
    void listingAnUnknownCabinIs404() {
        given()
                .when().get(BOOKINGS, UNKNOWN_ID)
                .then().spec(notFound("Cabin " + UNKNOWN_ID));
    }

    @Test
    @DisplayName("Booking with a cabin id that is not a number is 400")
    void bookingANonNumericCabinIs400() {
        given().contentType(JSON).header(IDEMPOTENCY_KEY, newKey()).body(guestBooking(D, D.plusDays(3)))
                .when().post(BOOKINGS, "abc")
                .then().spec(unreadableValue("cabinId"));
    }

    @Test
    @DisplayName("Listing with a cabin id that is not a number is 400")
    void listingANonNumericCabinIs400() {
        given()
                .when().get(BOOKINGS, "abc")
                .then().spec(unreadableValue("cabinId"));
    }
}
