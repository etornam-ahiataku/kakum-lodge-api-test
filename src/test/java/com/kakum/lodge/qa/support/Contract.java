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

    /** A 400 with exactly this message and these {@code fields}. */
    public static ResponseSpecification badRequest(String message, Map<String, String> fields) {
        return error(400, "Bad Request", equalTo(message), equalTo(fields));
    }

    /** A 400 for values that break a rule. {@code fields} says which, and why. */
    public static ResponseSpecification invalidFields(Map<String, String> fields) {
        return badRequest("Invalid request", fields);
    }

    /** A 400 for a body that is not JSON. */
    public static ResponseSpecification unreadableBody() {
        return badRequest("Malformed request body", Map.of());
    }

    /** A 400 for a body field of the wrong type, e.g. a word where a date belongs. */
    public static ResponseSpecification unreadableField(String field) {
        return badRequest("Malformed request body", Map.of(field, "has an invalid value"));
    }

    /** A 400 for a path or query parameter of the wrong type, e.g. a word where an id belongs. */
    public static ResponseSpecification invalidParameter(String name) {
        return badRequest("Invalid value for " + name, Map.of(name, "has an invalid value"));
    }

    /** A 404 whose message names what was not found, e.g. "Cabin 99". */
    public static ResponseSpecification notFound(String what) {
        return error(404, "Not Found", equalTo(what + " not found"), equalTo(Map.of()));
    }

    /** A 409 whose message contains this text. */
    public static ResponseSpecification conflict(String message) {
        return error(409, "Conflict", containsString(message), equalTo(Map.of()));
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

    private static ResponseSpecification error(
            int status, String error, Matcher<String> message, Matcher<?> fields) {
        return new ResponseSpecBuilder()
                .addResponseSpecification(json(status, "api-error"))
                .expectBody("status", equalTo(status))
                .expectBody("error", equalTo(error))
                .expectBody("message", message)
                .expectBody("fields", fields)
                .build();
    }
}
