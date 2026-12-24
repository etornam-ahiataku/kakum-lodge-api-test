package com.kakum.lodge.qa.tests;

import static org.hamcrest.Matchers.hasItems;

import com.kakum.lodge.qa.support.ApiTest;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;

@Epic("Contract")
@Feature("Published OpenAPI description")
@Tag("contract")
@DisplayName("Published OpenAPI description")
class OpenApiContractTest extends ApiTest {

    @ParameterizedTest(quoteTextArguments = false, name = "{0} {1} documents {2}")
    @CsvFileSource(resources = "/testdata/published-endpoints.csv",
            numLinesToSkip = 1, nullValues = "null")
    @Tag("positive")
    @DisplayName("TC-DOC-001 Every endpoint is still published with its status codes")
    void documentsItsStatusCodes(String method, String path, String statusCodes) {
        given()
                .when().get("/v3/api-docs")
                .then().statusCode(200)
                .body("paths.'" + path + "'." + method + ".responses.keySet()", hasItems(statusCodes.split(" ")));
    }
}
