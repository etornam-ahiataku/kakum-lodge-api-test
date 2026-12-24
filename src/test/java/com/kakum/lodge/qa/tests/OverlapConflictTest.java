package com.kakum.lodge.qa.tests;

import static com.kakum.lodge.qa.support.Contract.conflict;
import static com.kakum.lodge.qa.support.Contract.json;
import static com.kakum.lodge.qa.support.Fixtures.IDEMPOTENCY_KEY;
import static com.kakum.lodge.qa.support.Fixtures.newKey;
import static com.kakum.lodge.qa.support.Payloads.guestBooking;
import static io.restassured.http.ContentType.JSON;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;

import com.kakum.lodge.qa.support.ApiTest;
import com.kakum.lodge.qa.support.Fixtures;
import com.kakum.lodge.qa.support.Together;
import io.qameta.allure.Description;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.restassured.response.Response;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.junit.jupiter.params.provider.CsvSource;

/** Unless a test says otherwise, the existing stay is D+10 to D+15. */
@Epic("Guest app")
@Feature("Conflict detection")
@Tag("overlap")
@DisplayName("Conflict detection: a cabin is never booked twice for the same night")
class OverlapConflictTest extends ApiTest {

    private static final LocalDate TAKEN_FROM = D.plusDays(10);
    private static final LocalDate TAKEN_TO = D.plusDays(15);

    @Test
    @Severity(SeverityLevel.BLOCKER)
    @Tag("negative")
    @DisplayName("TC-OVL-001 PROOF: a stay overlapping an existing booking is refused with 409 and not created")
    @Description("Another guest already holds some of the nights. The cabin must not be double-booked.")
    void overlappingBookingIsRejectedWith409() {
        // given a cabin that is already booked
        long cabinId = fixtures.cabin();
        long existing = fixtures.guestBooking(cabinId, TAKEN_FROM, TAKEN_TO);
        LocalDate checkIn = TAKEN_FROM.plusDays(2);
        LocalDate checkOut = TAKEN_TO.plusDays(2);

        // when another guest asks for some of the same nights
        Response refused = given().contentType(JSON).header(IDEMPOTENCY_KEY, newKey())
                .body(guestBooking(checkIn, checkOut))
                .when().post(GUEST_BOOKINGS, cabinId);

        // then the request is refused clearly
        refused.then().spec(conflict(
                "Cabin " + cabinId + " is already booked for some of the nights " + checkIn + " to " + checkOut));

        // and the cabin still holds only the first booking
        given()
                .when().get(GUEST_BOOKINGS, cabinId)
                .then().spec(json(200, "booking-list"))
                .body("id", contains((int) existing))
                .body("checkIn", contains(TAKEN_FROM.toString()))
                .body("checkOut", contains(TAKEN_TO.toString()));
    }

    @ParameterizedTest(quoteTextArguments = false, name = "{0}: D+{1} to D+{2}")
    @CsvFileSource(resources = "/testdata/overlapping-stays.csv",
            numLinesToSkip = 1, nullValues = "null")
    @Severity(SeverityLevel.CRITICAL)
    @Tag("negative")
    @DisplayName("TC-OVL-002 Every kind of overlap is refused with 409")
    void everyKindOfOverlapIsRefused(String kind, int from, int to) {
        long cabinId = fixtures.cabin();
        long existing = fixtures.guestBooking(cabinId, TAKEN_FROM, TAKEN_TO);

        given().contentType(JSON).header(IDEMPOTENCY_KEY, newKey()).body(guestBooking(D.plusDays(from), D.plusDays(to)))
                .when().post(GUEST_BOOKINGS, cabinId)
                .then().spec(conflict("Cabin " + cabinId + " is already booked"));

        assertThat(fixtures.bookingIdsOf(cabinId)).containsExactly(existing);
    }

    @ParameterizedTest(quoteTextArguments = false, name = "{0}: D+{1} to D+{2}")
    @CsvSource({
            "leaving the day the other guest arrives, 8, 10",
            "arriving the day the other guest leaves, 15, 17"})
    @Tag("edge")
    @DisplayName("TC-OVL-003 Same-day turnover is not an overlap")
    void sameDayTurnoverIsAllowed(String kind, int from, int to) {
        long cabinId = fixtures.cabin();
        fixtures.guestBooking(cabinId, TAKEN_FROM, TAKEN_TO);

        given().contentType(JSON).header(IDEMPOTENCY_KEY, newKey()).body(guestBooking(D.plusDays(from), D.plusDays(to)))
                .when().post(GUEST_BOOKINGS, cabinId)
                .then().spec(json(201, "guest-booking"))
                .body("checkIn", equalTo(D.plusDays(from).toString()))
                .body("checkOut", equalTo(D.plusDays(to).toString()));
    }

    @Test
    @Severity(SeverityLevel.CRITICAL)
    @Tag("negative")
    @DisplayName("TC-OVL-004 A guest cannot book nights the front desk already sold")
    void overlapWithAFrontDeskBookingIsRefused() {
        long cabinId = fixtures.cabin();
        long existing = fixtures.frontDeskBooking(cabinId, TAKEN_FROM, TAKEN_TO);

        given().contentType(JSON).header(IDEMPOTENCY_KEY, newKey()).body(guestBooking(TAKEN_FROM, TAKEN_TO))
                .when().post(GUEST_BOOKINGS, cabinId)
                .then().spec(conflict("Cabin " + cabinId + " is already booked"));

        assertThat(fixtures.bookingIdsOf(cabinId)).containsExactly(existing);
    }

    @Test
    @Tag("positive")
    @DisplayName("TC-OVL-005 The same dates in a different cabin are free")
    void otherCabinsAreNotAffected() {
        fixtures.guestBooking(fixtures.cabin(), TAKEN_FROM, TAKEN_TO);
        long otherCabin = fixtures.cabin();

        given().contentType(JSON).header(IDEMPOTENCY_KEY, newKey()).body(guestBooking(TAKEN_FROM, TAKEN_TO))
                .when().post(GUEST_BOOKINGS, otherCabin)
                .then().spec(json(201, "guest-booking"))
                .body("cabinId", equalTo((int) otherCabin));
    }

    @Test
    @Tag("positive")
    @DisplayName("TC-OVL-006 Cancelling a booking frees its dates")
    void cancellingFreesTheDates() {
        long cabinId = fixtures.cabin();
        fixtures.cancelBooking(fixtures.guestBooking(cabinId, TAKEN_FROM, TAKEN_TO));

        given().contentType(JSON).header(IDEMPOTENCY_KEY, newKey()).body(guestBooking(TAKEN_FROM, TAKEN_TO))
                .when().post(GUEST_BOOKINGS, cabinId)
                .then().spec(json(201, "guest-booking"));
    }

    @Test
    @Severity(SeverityLevel.BLOCKER)
    @Tag("edge")
    @DisplayName("TC-OVL-007 10 guests asking for the same dates at once: one gets the cabin, nine are refused")
    void simultaneousRequestsForSameDatesBookOnce() throws Exception {
        long cabinId = fixtures.cabin();

        for (int round = 0; round < Together.ROUNDS; round++) {
            LocalDate checkIn = D.plusDays(round);

            List<HttpResponse<String>> responses =
                    Together.book(cabinId, Fixtures::newKey, guestBooking(checkIn, checkIn.plusDays(1)));

            assertThat(responses).as("status codes in round %d", round).extracting(HttpResponse::statusCode)
                    .containsExactlyInAnyOrder(201, 409, 409, 409, 409, 409, 409, 409, 409, 409);
            assertThat(fixtures.bookingIdsOf(cabinId)).as("bookings after round %d", round).hasSize(round + 1);
        }
    }
}
