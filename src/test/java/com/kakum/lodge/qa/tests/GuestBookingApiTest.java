package com.kakum.lodge.qa.tests;

import static com.kakum.lodge.qa.support.Contract.badRequest;
import static com.kakum.lodge.qa.support.Contract.invalidFields;
import static com.kakum.lodge.qa.support.Contract.invalidParameter;
import static com.kakum.lodge.qa.support.Contract.json;
import static com.kakum.lodge.qa.support.Contract.money;
import static com.kakum.lodge.qa.support.Contract.notFound;
import static com.kakum.lodge.qa.support.Contract.unreadableBody;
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
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.junit.jupiter.params.provider.ValueSource;

@Epic("Guest app")
@Feature("Booking a cabin")
@Tag("guest-booking")
@DisplayName("Guest bookings")
class GuestBookingApiTest extends ApiTest {

    private static final String KEY_RULE =
            "must be 8-64 characters of letters, digits, '-' or '_' (a UUID is recommended)";

    // ---- happy path ----

    @Test
    @Tag("positive")
    @DisplayName("TC-GST-001 Booking a cabin returns 201 with the priced booking and its headers")
    void booksACabin() {
        long cabinId = fixtures.cabin("Riverside QA", 4, "900.00");
        String key = newKey();

        Response booked = given().contentType(JSON).header(IDEMPOTENCY_KEY, key).body(guestBooking(D, D.plusDays(3)))
                .when().post(GUEST_BOOKINGS, cabinId);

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
    @Tag("positive")
    @DisplayName("TC-GST-002 A guest booking can be fetched at its Location and is listed under its cabin")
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
                .when().get(GUEST_BOOKINGS, cabinId)
                .then().spec(json(200, "booking-list"))
                .body("id", contains(id))
                .body("cabinId", contains((int) cabinId))
                .body("guestName", contains("Nana Asante"));
    }

    // ---- boundaries ----

    @Test
    @Tag("edge")
    @DisplayName("TC-GST-003 A cabin can be booked for exactly as many guests as it sleeps")
    void acceptsAFullCabin() {
        long cabinId = fixtures.cabin("Snug", 4, "900.00");

        given().contentType(JSON).header(IDEMPOTENCY_KEY, newKey())
                .body(with(guestBooking(D, D.plusDays(1)), "guests", 4))
                .when().post(GUEST_BOOKINGS, cabinId)
                .then().spec(json(201, "guest-booking"))
                .body("guests", equalTo(4));
    }

    @Test
    @Tag("negative")
    @DisplayName("TC-GST-004 One guest more than the cabin sleeps is refused with 400 on guests")
    void refusesOneGuestTooMany() {
        long cabinId = fixtures.cabin("Snug", 4, "900.00");

        given().contentType(JSON).header(IDEMPOTENCY_KEY, newKey())
                .body(with(guestBooking(D, D.plusDays(1)), "guests", 5))
                .when().post(GUEST_BOOKINGS, cabinId)
                .then().spec(badRequest("Too many guests for cabin Snug", Map.of("guests", "Snug sleeps at most 4")));

        assertThat(fixtures.bookingIdsOf(cabinId)).isEmpty();
    }

    @Test
    @Tag("edge")
    @DisplayName("TC-GST-005 A guest name of 100 characters is accepted")
    void acceptsTheLongestName() {
        String name = "N".repeat(100);

        given().contentType(JSON).header(IDEMPOTENCY_KEY, newKey())
                .body(with(guestBooking(D, D.plusDays(1)), "guestName", name))
                .when().post(GUEST_BOOKINGS, fixtures.cabin())
                .then().spec(json(201, "guest-booking"))
                .body("guestName", equalTo(name));
    }

    @ParameterizedTest(quoteTextArguments = false, name = "{0} characters")
    @ValueSource(ints = {8, 64})
    @Tag("edge")
    @DisplayName("TC-GST-007 The shortest and longest allowed Idempotency-Key are accepted")
    void acceptsBoundaryKeys(int length) {
        String key = (newKey() + newKey()).substring(0, length);

        given().contentType(JSON).header(IDEMPOTENCY_KEY, key).body(guestBooking(D, D.plusDays(1)))
                .when().post(GUEST_BOOKINGS, fixtures.cabin())
                .then().spec(json(201, "guest-booking"))
                .header(IDEMPOTENCY_KEY, equalTo(key));
    }

    @Test
    @Tag("edge")
    @DisplayName("TC-GST-008 A check-in today is accepted")
    void acceptsACheckInToday() {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);

        given().contentType(JSON).header(IDEMPOTENCY_KEY, newKey()).body(guestBooking(today, today.plusDays(1)))
                .when().post(GUEST_BOOKINGS, fixtures.cabin())
                .then().spec(json(201, "guest-booking"))
                .body("checkIn", equalTo(today.toString()));
    }

    // ---- invalid input ----

    @ParameterizedTest(quoteTextArguments = false, name = "{0} = {1} is refused: {2}")
    @CsvFileSource(resources = "/testdata/guest-booking-invalid-fields.csv",
            numLinesToSkip = 1, nullValues = "null")
    @Tag("negative")
    @DisplayName("TC-GST-010 An invalid booking is refused with 400 naming the field, and nothing is created")
    void refusesAnInvalidField(String field, String value, String reason) {
        long cabinId = fixtures.cabin();
        Object sent = "guests".equals(field) && value != null ? Integer.valueOf(value) : value;

        given().contentType(JSON).header(IDEMPOTENCY_KEY, newKey())
                .body(with(guestBooking(D, D.plusDays(3)), field, sent))
                .when().post(GUEST_BOOKINGS, cabinId)
                .then().spec(invalidFields(Map.of(field, reason)));

        assertThat(fixtures.bookingIdsOf(cabinId)).isEmpty();
    }

    @Test
    @Tag("negative")
    @DisplayName("TC-GST-006 A guest name of 101 characters is refused with 400")
    void refusesATooLongName() {
        given().contentType(JSON).header(IDEMPOTENCY_KEY, newKey())
                .body(with(guestBooking(D, D.plusDays(1)), "guestName", "N".repeat(101)))
                .when().post(GUEST_BOOKINGS, fixtures.cabin())
                .then().spec(invalidFields(Map.of("guestName", "size must be between 0 and 100")));
    }

    @ParameterizedTest(quoteTextArguments = false, name = "check-out {0} day(s) after check-in")
    @ValueSource(ints = {0, -1})
    @Tag("negative")
    @DisplayName("TC-GST-011 Check-out on or before check-in is refused with 400 on checkOut")
    void refusesCheckOutNotAfterCheckIn(int nights) {
        given().contentType(JSON).header(IDEMPOTENCY_KEY, newKey()).body(guestBooking(D, D.plusDays(nights)))
                .when().post(GUEST_BOOKINGS, fixtures.cabin())
                .then().spec(invalidFields(Map.of("checkOut", "must be after checkIn")));
    }

    @Test
    @Tag("negative")
    @DisplayName("TC-GST-009 A check-in yesterday is refused with 400 on checkIn")
    void refusesAPastCheckIn() {
        LocalDate yesterday = LocalDate.now(ZoneOffset.UTC).minusDays(1);

        given().contentType(JSON).header(IDEMPOTENCY_KEY, newKey())
                .body(guestBooking(yesterday, yesterday.plusDays(3)))
                .when().post(GUEST_BOOKINGS, fixtures.cabin())
                .then().spec(invalidFields(Map.of("checkIn", "must be a date in the present or in the future")));
    }

    @Test
    @Tag("negative")
    @DisplayName("TC-GST-012 A missing Idempotency-Key is refused with 400, and nothing is created")
    void refusesAMissingKey() {
        long cabinId = fixtures.cabin();

        given().contentType(JSON).body(guestBooking(D, D.plusDays(3)))
                .when().post(GUEST_BOOKINGS, cabinId)
                .then().spec(badRequest(
                        "Missing required header Idempotency-Key", Map.of(IDEMPOTENCY_KEY, "is required")));

        assertThat(fixtures.bookingIdsOf(cabinId)).isEmpty();
    }

    @ParameterizedTest(quoteTextArguments = false, name = "\"{0}\"")
    @ValueSource(strings = {
            "short-7",
            "a-key-of-65-characters-is-one-more-than-the-contract-allows-12345",
            "has spaces in it",
            "illegal$character"})
    @Tag("negative")
    @DisplayName("TC-GST-013 A malformed Idempotency-Key is refused with 400, and nothing is created")
    void refusesAMalformedKey(String key) {
        long cabinId = fixtures.cabin();

        given().contentType(JSON).header(IDEMPOTENCY_KEY, key).body(guestBooking(D, D.plusDays(3)))
                .when().post(GUEST_BOOKINGS, cabinId)
                .then().spec(badRequest("Invalid Idempotency-Key", Map.of(IDEMPOTENCY_KEY, KEY_RULE)));

        assertThat(fixtures.bookingIdsOf(cabinId)).isEmpty();
    }

    @Test
    @Tag("negative")
    @DisplayName("TC-GST-014 Unreadable JSON is refused with 400")
    void refusesUnreadableJson() {
        given().contentType(JSON).header(IDEMPOTENCY_KEY, newKey()).body("{ not json")
                .when().post(GUEST_BOOKINGS, fixtures.cabin())
                .then().spec(unreadableBody());
    }

    // ---- unknown and non-numeric cabin ----

    @Test
    @Tag("negative")
    @DisplayName("TC-GST-015 Booking an unknown cabin is 404")
    void bookingAnUnknownCabinIs404() {
        given().contentType(JSON).header(IDEMPOTENCY_KEY, newKey()).body(guestBooking(D, D.plusDays(3)))
                .when().post(GUEST_BOOKINGS, UNKNOWN_ID)
                .then().spec(notFound("Cabin " + UNKNOWN_ID));
    }

    @Test
    @Tag("negative")
    @DisplayName("TC-GST-016 Listing the bookings of an unknown cabin is 404")
    void listingAnUnknownCabinIs404() {
        given()
                .when().get(GUEST_BOOKINGS, UNKNOWN_ID)
                .then().spec(notFound("Cabin " + UNKNOWN_ID));
    }

    @Test
    @Tag("negative")
    @DisplayName("TC-GST-017 Booking with a cabin id that is not a number is 400")
    void bookingANonNumericCabinIs400() {
        given().contentType(JSON).header(IDEMPOTENCY_KEY, newKey()).body(guestBooking(D, D.plusDays(3)))
                .when().post(GUEST_BOOKINGS, "abc")
                .then().spec(invalidParameter("cabinId"));
    }

    @Test
    @Tag("negative")
    @DisplayName("TC-GST-018 Listing with a cabin id that is not a number is 400")
    void listingANonNumericCabinIs400() {
        given()
                .when().get(GUEST_BOOKINGS, "abc")
                .then().spec(invalidParameter("cabinId"));
    }
}
