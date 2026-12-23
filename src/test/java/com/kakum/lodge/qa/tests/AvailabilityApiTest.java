package com.kakum.lodge.qa.tests;

import static com.kakum.lodge.qa.support.Contract.badRequest;
import static com.kakum.lodge.qa.support.Contract.json;
import static com.kakum.lodge.qa.support.Contract.money;
import static com.kakum.lodge.qa.support.Contract.notFound;
import static com.kakum.lodge.qa.support.Contract.unreadableValue;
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
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@Epic("Guest app")
@Feature("Availability and price quote")
@DisplayName("Availability and price quote")
class AvailabilityApiTest extends ApiTest {

    private static final String AVAILABILITY = "/api/cabins/{cabinId}/availability";

    // ---- happy path ----

    @Test
    @DisplayName("Free dates are available, with the price of each night and the total")
    void freeDatesAreAvailable() {
        long cabinId = fixtures.cabin("Quiet Cabin", 4, "900.00");

        given().queryParam("checkIn", D.toString()).queryParam("checkOut", D.plusDays(3).toString()).queryParam("guests", 3)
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
    @DisplayName("Partly taken dates are unavailable and list exactly the taken nights")
    void takenNightsAreListed() {
        long cabinId = fixtures.cabin();
        fixtures.guestBooking(cabinId, D.plusDays(1), D.plusDays(3));

        given().queryParam("checkIn", D.toString()).queryParam("checkOut", D.plusDays(5).toString())
                .when().get(AVAILABILITY, cabinId)
                .then().spec(json(200, "availability"))
                .body("available", equalTo(false))
                .body("reasons", contains("DATES_TAKEN"))
                .body("unavailableNights", contains(D.plusDays(1).toString(), D.plusDays(2).toString()));
    }

    @Test
    @DisplayName("Too many guests makes the stay unavailable")
    void tooManyGuestsIsUnavailable() {
        given().queryParam("checkIn", D.toString()).queryParam("checkOut", D.plusDays(1).toString()).queryParam("guests", 5)
                .when().get(AVAILABILITY, fixtures.cabin())
                .then().spec(json(200, "availability"))
                .body("available", equalTo(false))
                .body("reasons", contains("OVER_CAPACITY"))
                .body("unavailableNights", empty());
    }

    @Test
    @DisplayName("Taken dates and too many guests are both reported")
    void bothReasonsAreReported() {
        long cabinId = fixtures.cabin();
        fixtures.guestBooking(cabinId, D, D.plusDays(1));

        given().queryParam("checkIn", D.toString()).queryParam("checkOut", D.plusDays(1).toString()).queryParam("guests", 5)
                .when().get(AVAILABILITY, cabinId)
                .then().spec(json(200, "availability"))
                .body("available", equalTo(false))
                .body("reasons", contains("DATES_TAKEN", "OVER_CAPACITY"));
    }

    @Test
    @DisplayName("Guests may be left out")
    void guestsIsOptional() {
        given().queryParam("checkIn", D.toString()).queryParam("checkOut", D.plusDays(1).toString())
                .when().get(AVAILABILITY, fixtures.cabin())
                .then().spec(json(200, "availability"))
                .body("guests", nullValue())
                .body("available", equalTo(true));
    }

    @Test
    @DisplayName("The quoted price is the price charged")
    void theQuoteIsThePriceCharged() {
        long cabinId = fixtures.cabin("Odd price", 4, "333.33");

        Response quote = given()
                .queryParam("checkIn", D.toString()).queryParam("checkOut", D.plusDays(3).toString()).queryParam("guests", 3)
                .when().get(AVAILABILITY, cabinId);
        quote.then().spec(json(200, "availability")).body("totalPrice", money("999.99"));

        fixtures.book(cabinId, newKey(), guestBooking(D, D.plusDays(3)))
                .then().spec(json(201, "guest-booking"))
                .body("totalPrice", equalTo(quote.path("totalPrice")))
                .body("priceBreakdown", equalTo(quote.path("priceBreakdown")));
    }

    @Test
    @DisplayName("Checking books nothing and reveals nothing about other guests")
    void checkingIsSafeAndPrivate() {
        long cabinId = fixtures.cabin();
        long existing = fixtures.guestBooking(cabinId, D, D.plusDays(1));

        given().queryParam("checkIn", D.toString()).queryParam("checkOut", D.plusDays(3).toString())
                .when().get(AVAILABILITY, cabinId)
                .then().spec(json(200, "availability"))
                .body(not(containsString("Nana Asante")))
                .body(not(containsString("0277001122")));

        assertThat(fixtures.bookingIdsOf(cabinId)).containsExactly(existing);
    }

    // ---- invalid input ----

    @Test
    @DisplayName("Missing dates are refused with 400 naming both")
    void missingDatesAre400() {
        given()
                .when().get(AVAILABILITY, fixtures.cabin())
                .then().spec(badRequest(Map.of("checkIn", "must not be null", "checkOut", "must not be null")));
    }

    @ParameterizedTest(quoteTextArguments = false, name = "check-in day {0}, check-out day {1}, {2} guest(s): {3} {4}")
    @CsvSource({
            "0,   0,   1, checkOut, must be after checkIn",
            "0,   -1,  1, checkOut, must be after checkIn",
            "-62, -59, 1, checkIn,  must be a date in the present or in the future",
            "0,   1,   0, guests,   must be greater than or equal to 1"})
    @DisplayName("Invalid dates or guests are refused with 400 naming the field")
    void invalidQueryIs400(int from, int to, int guests, String field, String reason) {
        given().queryParam("checkIn", D.plusDays(from).toString()).queryParam("checkOut", D.plusDays(to).toString())
                .queryParam("guests", guests)
                .when().get(AVAILABILITY, fixtures.cabin())
                .then().spec(badRequest(Map.of(field, reason)));
    }

    @Test
    @DisplayName("A date that is not a date is refused with 400 naming the field")
    void unreadableDateIs400() {
        given().queryParam("checkIn", "tomorrow").queryParam("checkOut", D.toString())
                .when().get(AVAILABILITY, fixtures.cabin())
                .then().spec(unreadableValue("checkIn"));
    }

    // ---- unknown and non-numeric cabin ----

    @Test
    @DisplayName("An unknown cabin is 404")
    void unknownCabinIs404() {
        given().queryParam("checkIn", D.toString()).queryParam("checkOut", D.plusDays(1).toString())
                .when().get(AVAILABILITY, UNKNOWN_ID)
                .then().spec(notFound("Cabin " + UNKNOWN_ID));
    }

    @Test
    @DisplayName("A cabin id that is not a number is 400")
    void nonNumericCabinIs400() {
        given().queryParam("checkIn", D.toString()).queryParam("checkOut", D.plusDays(1).toString())
                .when().get(AVAILABILITY, "abc")
                .then().spec(unreadableValue("cabinId"));
    }
}
