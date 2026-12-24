package com.kakum.lodge.qa.tests;

import static com.kakum.lodge.qa.support.Contract.invalidFields;
import static com.kakum.lodge.qa.support.Contract.invalidParameter;
import static com.kakum.lodge.qa.support.Contract.json;
import static com.kakum.lodge.qa.support.Contract.money;
import static com.kakum.lodge.qa.support.Contract.notFound;
import static com.kakum.lodge.qa.support.Fixtures.newKey;
import static com.kakum.lodge.qa.support.Payloads.guestBooking;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;

import com.kakum.lodge.qa.support.ApiTest;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@Epic("Guest app")
@Feature("Availability and price quote")
@Tag("availability")
@DisplayName("Availability and price quote")
class AvailabilityApiTest extends ApiTest {

    private static final String AVAILABILITY = "/api/cabins/{cabinId}/availability";

    // ---- happy path ----

    @Test
    @Tag("positive")
    @DisplayName("TC-AVL-001 Free dates are available, with the price of each night and the total")
    void freeDatesAreAvailable() {
        long cabinId = fixtures.cabin("Quiet Cabin", 4, "900.00");

        givenStay(D, D.plusDays(3)).queryParam("guests", 3)
                .when().get(AVAILABILITY, cabinId)
                .then().spec(json(200, "availability"))
                .body("cabinId", equalTo((int) cabinId))
                .body("cabinName", equalTo("Quiet Cabin"))
                .body("sleeps", equalTo(4))
                .body("checkIn", equalTo(D.toString()))
                .body("checkOut", equalTo(D.plusDays(3).toString()))
                .body("guests", equalTo(3))
                .body("available", equalTo(true))
                .body("reasons", empty())
                .body("unavailableNights", empty())
                .body("nights", equalTo(3))
                .body("priceBreakdown.night", contains(
                        D.toString(), D.plusDays(1).toString(), D.plusDays(2).toString()))
                .body("priceBreakdown.rate", everyItem(money("900.00")))
                .body("totalPrice", money("2700.00"));
    }

    @Test
    @Tag("positive")
    @DisplayName("TC-AVL-002 Partly taken dates are unavailable and list exactly the taken nights")
    void takenNightsAreListed() {
        long cabinId = fixtures.cabin();
        fixtures.guestBooking(cabinId, D.plusDays(1), D.plusDays(3));

        givenStay(D, D.plusDays(5))
                .when().get(AVAILABILITY, cabinId)
                .then().spec(json(200, "availability"))
                .body("available", equalTo(false))
                .body("reasons", contains("DATES_TAKEN"))
                .body("unavailableNights", contains(D.plusDays(1).toString(), D.plusDays(2).toString()));
    }

    @Test
    @Tag("edge")
    @DisplayName("TC-AVL-003 Too many guests makes the stay unavailable")
    void tooManyGuestsIsUnavailable() {
        givenStay(D, D.plusDays(1)).queryParam("guests", 5)
                .when().get(AVAILABILITY, fixtures.cabin())
                .then().spec(json(200, "availability"))
                .body("available", equalTo(false))
                .body("reasons", contains("OVER_CAPACITY"))
                .body("unavailableNights", empty());
    }

    @Test
    @Tag("edge")
    @DisplayName("TC-AVL-004 Taken dates and too many guests are both reported")
    void bothReasonsAreReported() {
        long cabinId = fixtures.cabin();
        fixtures.guestBooking(cabinId, D, D.plusDays(1));

        givenStay(D, D.plusDays(1)).queryParam("guests", 5)
                .when().get(AVAILABILITY, cabinId)
                .then().spec(json(200, "availability"))
                .body("available", equalTo(false))
                .body("reasons", contains("DATES_TAKEN", "OVER_CAPACITY"));
    }

    @Test
    @Tag("positive")
    @DisplayName("TC-AVL-005 Guests may be left out")
    void guestsIsOptional() {
        givenStay(D, D.plusDays(1))
                .when().get(AVAILABILITY, fixtures.cabin())
                .then().spec(json(200, "availability"))
                .body("guests", nullValue())
                .body("available", equalTo(true));
    }

    @Test
    @Tag("positive")
    @DisplayName("TC-AVL-006 The quoted price is the price charged")
    void theQuoteIsThePriceCharged() {
        long cabinId = fixtures.cabin("Odd price", 4, "333.33");

        Response quote = givenStay(D, D.plusDays(3)).queryParam("guests", 3)
                .when().get(AVAILABILITY, cabinId);
        quote.then().spec(json(200, "availability")).body("totalPrice", money("999.99"));

        fixtures.book(cabinId, newKey(), guestBooking(D, D.plusDays(3)))
                .then().spec(json(201, "guest-booking"))
                .body("totalPrice", equalTo(quote.path("totalPrice")))
                .body("priceBreakdown", equalTo(quote.path("priceBreakdown")));
    }

    @Test
    @Tag("positive")
    @DisplayName("TC-AVL-007 Checking books nothing and reveals nothing about other guests")
    void checkingIsSafeAndPrivate() {
        long cabinId = fixtures.cabin();
        long existing = fixtures.guestBooking(cabinId, D, D.plusDays(1));

        givenStay(D, D.plusDays(3))
                .when().get(AVAILABILITY, cabinId)
                .then().spec(json(200, "availability"))
                .body(not(containsString("Nana Asante")))
                .body(not(containsString("0277001122")));

        assertThat(fixtures.bookingIdsOf(cabinId)).containsExactly(existing);
    }

    // ---- invalid input ----

    @Test
    @Tag("negative")
    @DisplayName("TC-AVL-008 Missing dates are refused with 400 naming both")
    void missingDatesAre400() {
        given()
                .when().get(AVAILABILITY, fixtures.cabin())
                .then().spec(invalidFields(Map.of("checkIn", "must not be null", "checkOut", "must not be null")));
    }

    @ParameterizedTest(quoteTextArguments = false, name = "check-in day {0}, check-out day {1}, {2} guest(s): {3} {4}")
    @CsvSource({
            "0,   0,   1, checkOut, must be after checkIn",
            "0,   -1,  1, checkOut, must be after checkIn",
            "-61, -59, 1, checkIn,  must be a date in the present or in the future",
            "0,   1,   0, guests,   must be greater than or equal to 1"})
    @Tag("negative")
    @DisplayName("TC-AVL-009 Invalid dates or guests are refused with 400 naming the field")
    void invalidQueryIs400(int from, int to, int guests, String field, String reason) {
        givenStay(D.plusDays(from), D.plusDays(to))
                .queryParam("guests", guests)
                .when().get(AVAILABILITY, fixtures.cabin())
                .then().spec(invalidFields(Map.of(field, reason)));
    }

    @Test
    @Tag("negative")
    @DisplayName("TC-AVL-010 A date that is not a date is refused with 400 naming the field")
    void unreadableDateIs400() {
        given().queryParam("checkIn", "tomorrow").queryParam("checkOut", D.toString())
                .when().get(AVAILABILITY, fixtures.cabin())
                .then().spec(invalidFields(Map.of("checkIn", "has an invalid value")));
    }

    // ---- unknown and non-numeric cabin ----

    @Test
    @Tag("negative")
    @DisplayName("TC-AVL-011 An unknown cabin is 404")
    void unknownCabinIs404() {
        givenStay(D, D.plusDays(1))
                .when().get(AVAILABILITY, UNKNOWN_ID)
                .then().spec(notFound("Cabin " + UNKNOWN_ID));
    }

    @Test
    @Tag("negative")
    @DisplayName("TC-AVL-012 A cabin id that is not a number is 400")
    void nonNumericCabinIs400() {
        givenStay(D, D.plusDays(1))
                .when().get(AVAILABILITY, "abc")
                .then().spec(invalidParameter("cabinId"));
    }

    /** A request that asks about the stay from {@code checkIn} to {@code checkOut}. */
    private static RequestSpecification givenStay(LocalDate checkIn, LocalDate checkOut) {
        return given().queryParam("checkIn", checkIn.toString()).queryParam("checkOut", checkOut.toString());
    }
}
