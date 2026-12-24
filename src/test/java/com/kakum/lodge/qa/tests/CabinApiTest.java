package com.kakum.lodge.qa.tests;

import static com.kakum.lodge.qa.support.Contract.invalidFields;
import static com.kakum.lodge.qa.support.Contract.invalidParameter;
import static com.kakum.lodge.qa.support.Contract.json;
import static com.kakum.lodge.qa.support.Contract.money;
import static com.kakum.lodge.qa.support.Contract.notFound;
import static com.kakum.lodge.qa.support.Contract.unreadableBody;
import static com.kakum.lodge.qa.support.Payloads.cabin;
import static com.kakum.lodge.qa.support.Payloads.with;
import static io.restassured.http.ContentType.JSON;
import static org.hamcrest.Matchers.emptyString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;

import com.kakum.lodge.qa.support.ApiTest;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.restassured.http.Method;
import io.restassured.response.Response;
import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.junit.jupiter.params.provider.EnumSource;

@Epic("Front desk")
@Feature("Cabins")
@Tag("cabins")
@DisplayName("Cabins")
class CabinApiTest extends ApiTest {

    private static final Map<String, Object> VALID = cabin("Canopy Annex", 4, "900.00");

    // ---- happy path ----

    @Test
    @Tag("positive")
    @DisplayName("TC-CAB-001 Creating a cabin returns 201, the cabin, and a Location that leads to it")
    void createsACabin() {
        Response created = given().contentType(JSON).body(VALID)
                .when().post("/api/cabins");

        created.then().spec(json(201, "cabin"));
        int id = created.path("id");
        fixtures.track(id);
        created.then()
                .header("Location", equalTo(BASE_URL + "/api/cabins/" + id))
                .body("name", equalTo("Canopy Annex"))
                .body("sleeps", equalTo(4))
                .body("nightlyRate", money("900.00"));

        given()
                .when().get(created.header("Location"))
                .then().spec(json(200, "cabin"))
                .body("id", equalTo(id))
                .body("name", equalTo("Canopy Annex"))
                .body("sleeps", equalTo(4))
                .body("nightlyRate", money("900.00"));
    }

    @Test
    @Tag("edge")
    @DisplayName("TC-CAB-002 The smallest valid cabin (sleeps 1, rate 0) is accepted")
    void createsTheSmallestValidCabin() {
        Response created = given().contentType(JSON).body(cabin("Tent pitch", 1, "0"))
                .when().post("/api/cabins");

        created.then().spec(json(201, "cabin"));
        fixtures.track(created.<Integer>path("id"));
        created.then()
                .body("sleeps", equalTo(1))
                .body("nightlyRate", money("0"));
    }

    @Test
    @Tag("positive")
    @DisplayName("TC-CAB-003 The list of cabins includes a new cabin")
    void listsCabins() {
        long id = fixtures.cabin("Listed cabin", 2, "650.00");

        given()
                .when().get("/api/cabins")
                .then().spec(json(200, "cabin-list"))
                .body("id", hasItem((int) id))
                .body("find { it.id == " + id + " }.name", equalTo("Listed cabin"))
                .body("find { it.id == " + id + " }.sleeps", equalTo(2))
                .body("find { it.id == " + id + " }.nightlyRate", money("650.00"));
    }

    @Test
    @Tag("positive")
    @DisplayName("TC-CAB-004 Updating a cabin returns the new values and keeps them")
    void updatesACabin() {
        long id = fixtures.cabin();

        given().contentType(JSON).body(cabin("Renamed", 6, "1200.50"))
                .when().put("/api/cabins/{id}", id)
                .then().spec(json(200, "cabin"))
                .body("id", equalTo((int) id))
                .body("name", equalTo("Renamed"))
                .body("sleeps", equalTo(6))
                .body("nightlyRate", money("1200.50"));

        given()
                .when().get("/api/cabins/{id}", id)
                .then().spec(json(200, "cabin"))
                .body("name", equalTo("Renamed"))
                .body("sleeps", equalTo(6))
                .body("nightlyRate", money("1200.50"));
    }

    @Test
    @Tag("positive")
    @DisplayName("TC-CAB-005 Deleting a cabin returns 204 with no body, and the cabin is gone")
    void deletesACabin() {
        long id = fixtures.cabin();

        given()
                .when().delete("/api/cabins/{id}", id)
                .then().statusCode(204)
                .body(emptyString());

        given()
                .when().get("/api/cabins/{id}", id)
                .then().spec(notFound("Cabin " + id));
    }

    // ---- invalid input ----

    @ParameterizedTest(quoteTextArguments = false, name = "{0} = {1} is refused: {2}")
    @CsvFileSource(resources = "/testdata/cabin-invalid-fields.csv",
            numLinesToSkip = 1, nullValues = "null")
    @Tag("negative")
    @DisplayName("TC-CAB-006 An invalid cabin is refused with 400 naming the field")
    void refusesAnInvalidField(String field, String value, String reason) {
        Object sent = value == null || "name".equals(field) ? value : new BigDecimal(value);

        given().contentType(JSON).body(with(VALID, field, sent))
                .when().post("/api/cabins")
                .then().spec(invalidFields(Map.of(field, reason)));
    }

    @Test
    @Tag("negative")
    @DisplayName("TC-CAB-007 Every invalid field is reported at once")
    void reportsAllInvalidFields() {
        given().contentType(JSON).body(cabin(" ", 0, "-1"))
                .when().post("/api/cabins")
                .then().spec(invalidFields(Map.of(
                        "name", "must not be blank",
                        "sleeps", "must be greater than or equal to 1",
                        "nightlyRate", "must be greater than or equal to 0.00")));
    }

    @Test
    @Tag("negative")
    @DisplayName("TC-CAB-008 Unreadable JSON is refused with 400")
    void refusesUnreadableJson() {
        given().contentType(JSON).body("{ not json")
                .when().post("/api/cabins")
                .then().spec(unreadableBody());
    }

    @Test
    @Tag("negative")
    @DisplayName("TC-CAB-009 An invalid update is refused and leaves the cabin unchanged")
    void anInvalidUpdateChangesNothing() {
        long id = fixtures.cabin("Before", 4, "900.00");

        given().contentType(JSON).body(cabin("After", 0, "900.00"))
                .when().put("/api/cabins/{id}", id)
                .then().spec(invalidFields(Map.of("sleeps", "must be greater than or equal to 1")));

        given()
                .when().get("/api/cabins/{id}", id)
                .then().spec(json(200, "cabin"))
                .body("name", equalTo("Before"))
                .body("sleeps", equalTo(4));
    }

    // ---- unknown and non-numeric ids ----

    @ParameterizedTest(quoteTextArguments = false, name = "{0}")
    @EnumSource(value = Method.class, names = {"GET", "PUT", "DELETE"})
    @Tag("negative")
    @DisplayName("TC-CAB-010 An unknown cabin is 404")
    void unknownCabinIs404(Method method) {
        given().contentType(JSON).body(VALID)
                .when().request(method, "/api/cabins/{id}", UNKNOWN_ID)
                .then().spec(notFound("Cabin " + UNKNOWN_ID));
    }

    @ParameterizedTest(quoteTextArguments = false, name = "{0}")
    @EnumSource(value = Method.class, names = {"GET", "PUT", "DELETE"})
    @Tag("negative")
    @DisplayName("TC-CAB-011 A cabin id that is not a number is 400")
    void nonNumericIdIs400(Method method) {
        given().contentType(JSON).body(VALID)
                .when().request(method, "/api/cabins/{id}", "abc")
                .then().spec(invalidParameter("id"));
    }
}
