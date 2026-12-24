package com.kakum.lodge.qa.support;

import static io.restassured.config.JsonConfig.jsonConfig;
import static io.restassured.config.LogConfig.logConfig;

import io.qameta.allure.restassured.AllureRestAssured;
import io.restassured.RestAssured;
import io.restassured.builder.RequestSpecBuilder;
import io.restassured.config.RestAssuredConfig;
import io.restassured.common.config.NumberReturnType;
import io.restassured.specification.RequestSpecification;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Objects;
import org.junit.jupiter.api.AfterEach;

/** Base of every test: how to reach the API, shared test data, and clean-up after each test. */
public abstract class ApiTest {

    /** Where the API runs. Set the environment variable API_BASE_URL to test another address. */
    public static final String BASE_URL =
            Objects.requireNonNullElse(System.getenv("API_BASE_URL"), "http://localhost:8080");

    /** A cabin's bookings, where guests book. */
    protected static final String GUEST_BOOKINGS = "/api/cabins/{cabinId}/bookings";

    /** An id no cabin or booking will ever have. */
    protected static final long UNKNOWN_ID = 999_999_999L;

    /** First night used by the tests. Relative to today, so the suite never expires. */
    protected static final LocalDate D = LocalDate.now(ZoneOffset.UTC).plusDays(60);

    /** Money is read as BigDecimal, so 900.00 is compared exactly and never as a float. */
    private static final RequestSpecification API = new RequestSpecBuilder()
            .setBaseUri(BASE_URL)
            .setConfig(RestAssuredConfig.config()
                    .jsonConfig(jsonConfig().numberReturnType(NumberReturnType.BIG_DECIMAL))
                    .logConfig(logConfig().enableLoggingOfRequestAndResponseIfValidationFails()))
            .addFilter(new AllureRestAssured())
            .build();

    /** Creates the cabins and bookings a test needs. A new instance per test, so nothing is shared. */
    protected final Fixtures fixtures = new Fixtures();

    /** Starts every request. Hides RestAssured.given() so no test can forget the shared settings. */
    protected static RequestSpecification given() {
        return RestAssured.given().spec(API);
    }

    @AfterEach
    void removeTestData() {
        fixtures.cleanUp();
    }
}
