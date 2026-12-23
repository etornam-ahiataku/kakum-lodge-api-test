package com.kakum.lodge.qa.support;

import static io.restassured.module.jsv.JsonSchemaValidator.matchesJsonSchemaInClasspath;
import static org.hamcrest.Matchers.comparesEqualTo;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;

import io.restassured.builder.ResponseSpecBuilder;
import io.restassured.http.ContentType;
import io.restassured.specification.ResponseSpecification;
import java.math.BigDecimal;
import java.util.Map;
import org.hamcrest.FeatureMatcher;
import org.hamcrest.Matcher;

/** What the OpenAPI contract promises about a response: status, content type and complete body shape. */
public final class Contract {

    private Contract() {}

    /** A JSON response with this status whose body matches {@code schemas/<schema>.json}. */
    public static ResponseSpecification json(int status, String schema) {
        return new ResponseSpecBuilder()
                .expectStatusCode(status)
                .expectContentType(ContentType.JSON)
                .expectBody(matchesJsonSchemaInClasspath("schemas/" + schema + ".json"))
                .build();
    }

    /** A 400 whose {@code fields} are exactly these. */
    public static ResponseSpecification badRequest(Map<String, String> fields) {
        return error(400, "Bad Request", equalTo(fields));
    }

    /** A 400 raised by a value that cannot be read, e.g. a word where a number belongs. */
    public static ResponseSpecification unreadableValue(String field) {
        return badRequest(Map.of(field, "has an invalid value"));
    }

    /** A 404 whose message names what was not found, e.g. "Cabin 99". */
    public static ResponseSpecification notFound(String what) {
        return withMessage(error(404, "Not Found", equalTo(Map.of())), what + " not found");
    }

    /** A 409 whose message contains this text. */
    public static ResponseSpecification conflict(String message) {
        return withMessage(error(409, "Conflict", equalTo(Map.of())), message);
    }

    /** Compares money by value, so 2700, 2700.0 and 2700.00 are the same price. */
    public static Matcher<Number> money(String amount) {
        return new FeatureMatcher<>(comparesEqualTo(new BigDecimal(amount)), "an amount of", "amount") {
            @Override
            protected BigDecimal featureValueOf(Number actual) {
                return new BigDecimal(actual.toString());
            }
        };
    }

    private static ResponseSpecification error(int status, String error, Matcher<?> fields) {
        return new ResponseSpecBuilder()
                .addResponseSpecification(json(status, "api-error"))
                .expectBody("status", equalTo(status))
                .expectBody("error", equalTo(error))
                .expectBody("fields", fields)
                .build();
    }

    private static ResponseSpecification withMessage(ResponseSpecification spec, String message) {
        return new ResponseSpecBuilder()
                .addResponseSpecification(spec)
                .expectBody("message", containsString(message))
                .build();
    }
}
