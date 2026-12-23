package com.kakum.lodge.qa.support;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/** Valid request bodies. Tests change one field with {@link #with} to make them invalid. */
public final class Payloads {

    private Payloads() {}

    public static Map<String, Object> cabin(String name, int sleeps, String nightlyRate) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", name);
        body.put("sleeps", sleeps);
        body.put("nightlyRate", new BigDecimal(nightlyRate));
        return body;
    }

    public static Map<String, Object> frontDeskBooking(long cabinId, LocalDate checkIn, LocalDate checkOut) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("cabinId", cabinId);
        body.put("checkIn", checkIn.toString());
        body.put("checkOut", checkOut.toString());
        body.put("guests", 2);
        body.put("guestName", "Efua Sarpong");
        body.put("phone", "0246677889");
        return body;
    }

    public static Map<String, Object> guestBooking(LocalDate checkIn, LocalDate checkOut) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("checkIn", checkIn.toString());
        body.put("checkOut", checkOut.toString());
        body.put("guests", 3);
        body.put("guestName", "Nana Asante");
        body.put("phone", "0277001122");
        return body;
    }

    /** A copy of the body with one field changed. A null value is sent as JSON null. */
    public static Map<String, Object> with(Map<String, Object> body, String field, Object value) {
        Map<String, Object> copy = new LinkedHashMap<>(body);
        copy.put(field, value);
        return copy;
    }
}
