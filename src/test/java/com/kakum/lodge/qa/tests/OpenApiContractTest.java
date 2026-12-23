package com.kakum.lodge.qa.tests;

import static org.hamcrest.Matchers.hasItems;

import com.kakum.lodge.qa.support.ApiTest;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@Epic("Contract")
@Feature("Published OpenAPI description")
@DisplayName("Published OpenAPI description")
class OpenApiContractTest extends ApiTest {

    @ParameterizedTest(quoteTextArguments = false, name = "{0} {1} documents {2}")
    @CsvSource({
            "get,    /api/cabins,                        200",
            "post,   /api/cabins,                        201 400",
            "get,    /api/cabins/{id},                   200 400 404",
            "put,    /api/cabins/{id},                   200 400 404",
            "delete, /api/cabins/{id},                   204 400 404",
            "get,    /api/bookings,                      200 400",
            "post,   /api/bookings,                      201 400 404",
            "get,    /api/bookings/{id},                 200 400 404",
            "put,    /api/bookings/{id},                 200 400 404",
            "delete, /api/bookings/{id},                 204 400 404",
            "get,    /api/bookings/{id}/history,         200 400 404",
            "get,    /api/cabins/{cabinId}/bookings,     200 400 404",
            "post,   /api/cabins/{cabinId}/bookings,     201 400 404 409",
            "get,    /api/cabins/{cabinId}/availability, 200 400 404"})
    @DisplayName("Every endpoint is still published with its status codes")
    void documentsItsStatusCodes(String method, String path, String statusCodes) {
        given()
                .when().get("/v3/api-docs")
                .then().statusCode(200)
                .body("paths.'" + path + "'." + method + ".responses.keySet()", hasItems(statusCodes.split(" ")));
    }
}
