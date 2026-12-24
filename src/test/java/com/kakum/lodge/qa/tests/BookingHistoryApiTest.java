package com.kakum.lodge.qa.tests;

import static com.kakum.lodge.qa.support.Contract.invalidParameter;
import static com.kakum.lodge.qa.support.Contract.json;
import static com.kakum.lodge.qa.support.Contract.money;
import static com.kakum.lodge.qa.support.Contract.notFound;
import static com.kakum.lodge.qa.support.Fixtures.newKey;
import static com.kakum.lodge.qa.support.Payloads.frontDeskBooking;
import static com.kakum.lodge.qa.support.Payloads.guestBooking;
import static com.kakum.lodge.qa.support.Payloads.with;
import static io.restassured.http.ContentType.JSON;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;

import com.kakum.lodge.qa.support.ApiTest;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.restassured.response.Response;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Epic("Front desk")
@Feature("Booking history")
@Tag("history")
@DisplayName("Booking history")
class BookingHistoryApiTest extends ApiTest {

    private static final String HISTORY = "/api/bookings/{id}/history";

    @Test
    @Tag("positive")
    @DisplayName("TC-HIS-001 Create, update and cancel are all kept, in order, after the booking is gone")
    void keepsEveryChangeAfterCancellation() {
        long cabinId = fixtures.cabin();
        long id = fixtures.frontDeskBooking(cabinId, D, D.plusDays(2));
        given().contentType(JSON).body(with(frontDeskBooking(cabinId, D, D.plusDays(4)), "guests", 3))
                .put("/api/bookings/{id}", id).then().statusCode(200);
        fixtures.cancelBooking(id);

        Response history = given()
                .when().get(HISTORY, id);

        history.then().spec(json(200, "booking-history"))
                .body("type", contains("CREATED", "UPDATED", "CANCELLED"))
                .body("source", everyItem(equalTo("FRONT_DESK")))
                .body("bookingId", everyItem(equalTo((int) id)))
                .body("cabinId", everyItem(equalTo((int) cabinId)))
                .body("checkIn", everyItem(equalTo(D.toString())))
                .body("checkOut", contains(
                        D.plusDays(2).toString(), D.plusDays(4).toString(), D.plusDays(4).toString()))
                .body("guests", contains(2, 3, 3))
                .body("guestName", everyItem(equalTo("Efua Sarpong")))
                .body("phone", everyItem(equalTo("0246677889")))
                .body("totalPrice", everyItem(nullValue()));
        assertThat(history.jsonPath().getList("sequence", Long.class)).isSorted().doesNotHaveDuplicates();
    }

    @Test
    @Tag("positive")
    @DisplayName("TC-HIS-002 A guest booking is recorded once, with its source, price and time")
    void recordsAGuestBookingWithItsPrice() {
        long cabinId = fixtures.cabin("Priced", 4, "900.00");
        Response booked = fixtures.book(cabinId, newKey(), guestBooking(D, D.plusDays(3)));
        int id = booked.then().statusCode(201).extract().path("id");

        given()
                .when().get(HISTORY, id)
                .then().spec(json(200, "booking-history"))
                .body("", hasSize(1))
                .body("[0].type", equalTo("CREATED"))
                .body("[0].source", equalTo("GUEST_APP"))
                .body("[0].occurredAt", equalTo(booked.path("bookedAt")))
                .body("[0].bookingId", equalTo(id))
                .body("[0].cabinId", equalTo((int) cabinId))
                .body("[0].checkIn", equalTo(D.toString()))
                .body("[0].checkOut", equalTo(D.plusDays(3).toString()))
                .body("[0].guests", equalTo(3))
                .body("[0].guestName", equalTo("Nana Asante"))
                .body("[0].phone", equalTo("0277001122"))
                .body("[0].totalPrice", money("2700.00"));
    }

    @Test
    @Tag("negative")
    @DisplayName("TC-HIS-003 The history of a booking that never existed is 404")
    void unknownBookingIs404() {
        given()
                .when().get(HISTORY, UNKNOWN_ID)
                .then().spec(notFound("Booking " + UNKNOWN_ID));
    }

    @Test
    @Tag("negative")
    @DisplayName("TC-HIS-004 A booking id that is not a number is 400")
    void nonNumericIdIs400() {
        given()
                .when().get(HISTORY, "abc")
                .then().spec(invalidParameter("id"));
    }
}
