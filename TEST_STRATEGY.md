# Kakum Lodge booking API: test plan and strategy

**Version** 2.0 · **Last updated** 24 Dec 2026 · **Owner** QA, etornam-ahiataku · **API version** 1.1.0

## 1. Introduction

Kakum Lodge rents out cabins. Its API is used by two clients:

* the **front desk**, to manage cabins and bookings;
* the **guest app**, to check availability and book a cabin over an unreliable connection.

An untested change once let a guest be double-booked. This plan describes the automated tests that must pass
before a change reaches the front desk.

Requirements come from the manager's brief and the API's OpenAPI description. The IDs are ours, for tracing.

| ID | Requirement |
|---|---|
| REQ-01 | Repeating a create request never makes a second booking |
| REQ-02 | A guest booking that overlaps an existing one is refused |
| REQ-03 | Every endpoint keeps its contract: status code, headers and body |
| REQ-04 | Invalid input is refused with an error that says what is wrong, and changes nothing |
| REQ-05 | Every change to a booking is kept in its history |
| REQ-06 | The price quoted is the price charged |

## 2. Scope and objectives

**In scope:** all 14 endpoints in section 4, called over real HTTP.

**Out of scope:** load and security testing (the API has no login), Swagger UI, and data surviving a restart (the
API stores data in memory by design). The API's source is never changed.

**Objectives, and when we are done:**

* every endpoint has at least one positive test, and a negative test for every error it documents;
* REQ-01 and REQ-02 each have a dedicated proof test and a concurrency test;
* the whole suite passes. Any failed test fails the build. Failed tests are not retried or ignored.

### The two proof tests

| Guarantee | Test case | Automated test |
|---|---|---|
| **Create is safe under retry** | TC-RTY-001 | `RetrySafetyTest.retryWithSameKeyCreatesNoDuplicate` |
| **Overlapping booking is rejected** | TC-OVL-001 | `OverlapConflictTest.overlappingBookingIsRejectedWith409` |

## 3. Test approach and techniques

| Technique | How it is used |
|---|---|
| Black box | Only requests and responses. No knowledge of the code is needed |
| Positive, negative and edge cases | Every test has one of these types, also as a JUnit tag |
| Boundary values | Capacity 4 and 5 guests, name 100 and 101 characters, key 7, 8, 64 and 65 characters, check-in yesterday and today |
| Equivalence classes | One example per kind of overlap and per kind of invalid field |
| Data-driven | Larger tables are CSV files in `src/test/resources/testdata` |
| Concurrency | 10 requests at the same moment, repeated 30 times |

**Every response is checked for:** status code, `Content-Type`, other relevant headers such as `Location`, the shape
of the whole body (a JSON Schema), and the values that matter to the scenario. A refused create is also checked to
have stored nothing where that is the risk.

**New fields are allowed.** Seasonal pricing may add some. Schemas require every promised field and ignore extra
ones, so unrelated tests do not break.

**Independence.** Every test creates its own cabin and removes it afterwards. Tests run in any order.

## 4. Endpoints

| # | Endpoint | Success | Errors | Test cases |
|---|---|---|---|---|
| 1 | `GET /api/cabins` | 200 | none | CAB-003 |
| 2 | `GET /api/cabins/{id}` | 200 | 400, 404 | CAB-001, 010, 011 |
| 3 | `POST /api/cabins` | 201 | 400 | CAB-001, 002, 006 to 008 |
| 4 | `PUT /api/cabins/{id}` | 200 | 400, 404 | CAB-004, 009 to 011 |
| 5 | `DELETE /api/cabins/{id}` | 204 | 400, 404 | CAB-005, 010, 011 |
| 6 | `GET /api/bookings` | 200 | 400 | FDB-002 to 004, 012 |
| 7 | `GET /api/bookings/{id}` | 200 | 400, 404 | FDB-001, 016, 017 |
| 8 | `POST /api/bookings` | 201 | 400, 404 | FDB-001, 007 to 011, 014 |
| 9 | `PUT /api/bookings/{id}` | 200 | 400, 404 | FDB-005, 013, 015 to 017 |
| 10 | `DELETE /api/bookings/{id}` | 204 | 400, 404 | FDB-006, 016, 017 |
| 11 | `POST /api/cabins/{cabinId}/bookings` | 201 | 400, 404, 409 | GST-001, 003 to 015, 017, all RTY and OVL |
| 12 | `GET /api/cabins/{cabinId}/bookings` | 200 | 400, 404 | GST-002, 016, 018 |
| 13 | `GET /api/cabins/{cabinId}/availability` | 200 | 400, 404 | all AVL |
| 14 | `GET /api/bookings/{id}/history` | 200 | 400, 404 | all HIS |

DOC-001 also checks that all 14 are still published with these codes.

## 5. Test cases

77 test cases. Some run several times with different data, which makes **131 runs**.

**How to read the tables**

* **D** is 60 days from today, and D+3 is three days later.
* Unless a row says otherwise, the precondition is **a new cabin that sleeps 4 at 900.00 a night, with no bookings**.
* Unless a row says otherwise, request bodies are valid, and bodies are sent as `Content-Type: application/json`.
* A valid **guest booking** is: `{"checkIn": D, "checkOut": D+3, "guests": 3, "guestName": "Nana Asante", "phone": "0277001122"}`
  with a new `Idempotency-Key` header.
* A valid **front desk booking** is: `{"cabinId": the cabin, "checkIn": D, "checkOut": D+2, "guests": 2,
  "guestName": "Efua Sarpong", "phone": "0246677889"}`.
* A **400, 404 or 409** always has the body `{timestamp, status, error, message, fields}`. For a 400, `fields` names
  each wrong field.
* An **unknown** id is 999999999. A **non-numeric** id is `abc`.

**Actual result and Pass/Fail** are recorded by each run in the Allure report, where every test starts with its
test case ID.

### A test case in full

| Field | TC-OVL-001 |
|---|---|
| Title | Refuse a stay that overlaps an existing booking |
| Requirement | REQ-02 |
| Type | Negative |
| Preconditions | The cabin is booked from D+10 to D+15 |
| Steps | 1. `POST /api/cabins/{cabinId}/bookings` for D+12 to D+17 with a new key. 2. `GET /api/cabins/{cabinId}/bookings` |
| Expected result | **1. 409**, message "Cabin … is already booked for some of the nights …". **2. Only the first booking is listed** |
| Automated by | `OverlapConflictTest.overlappingBookingIsRejectedWith409` |

### Cabins (REQ-03, REQ-04): [CabinApiTest](src/test/java/com/kakum/lodge/qa/tests/CabinApiTest.java)

| ID | Endpoint | Scenario | Type | Precondition | Request data | Expected result | Automated test |
|---|---|---|---|---|---|---|---|
| TC-CAB-001 | `POST /api/cabins` | Create a cabin | Positive | None | "Canopy Annex", sleeps 4, 900.00 | **201**, the cabin, `Location`. GET at `Location` returns the same cabin | `createsACabin` |
| TC-CAB-002 | `POST /api/cabins` | Smallest valid cabin | Edge | None | sleeps 1, rate 0 | **201** with those values | `createsTheSmallestValidCabin` |
| TC-CAB-003 | `GET /api/cabins` | List cabins | Positive | A cabin exists | None | **200**, list includes it with all its values | `listsCabins` |
| TC-CAB-004 | `PUT /api/cabins/{id}` | Change a cabin | Positive | A cabin exists | "Renamed", sleeps 6, 1200.50 | **200** with new values. A later GET shows them | `updatesACabin` |
| TC-CAB-005 | `DELETE /api/cabins/{id}` | Remove a cabin | Positive | A cabin exists | Its id | **204**, no body. A later GET returns 404 | `deletesACabin` |
| TC-CAB-006 | `POST /api/cabins` | One invalid field | Negative | None | [cabin-invalid-fields.csv](src/test/resources/testdata/cabin-invalid-fields.csv), 6 rows | **400** naming the field and reason | `refusesAnInvalidField` |
| TC-CAB-007 | `POST /api/cabins` | Several invalid fields | Negative | None | blank name, sleeps 0, rate -1 | **400** naming all three | `reportsAllInvalidFields` |
| TC-CAB-008 | `POST /api/cabins` | Unreadable JSON | Negative | None | `{ not json` | **400** "Malformed request body" | `refusesUnreadableJson` |
| TC-CAB-009 | `PUT /api/cabins/{id}` | Invalid change | Negative | A cabin exists | sleeps 0 | **400** on `sleeps`. Cabin unchanged | `anInvalidUpdateChangesNothing` |
| TC-CAB-010 | `GET`, `PUT`, `DELETE /api/cabins/{id}` | Unknown cabin | Negative | None | Unknown id | **404** "Cabin 999999999 not found" | `unknownCabinIs404` |
| TC-CAB-011 | `GET`, `PUT`, `DELETE /api/cabins/{id}` | Id is not a number | Negative | None | Id `abc` | **400** on `id` | `nonNumericIdIs400` |

### Front desk bookings (REQ-03, REQ-04): [FrontDeskBookingApiTest](src/test/java/com/kakum/lodge/qa/tests/FrontDeskBookingApiTest.java)

| ID | Endpoint | Scenario | Type | Precondition | Request data | Expected result | Automated test |
|---|---|---|---|---|---|---|---|
| TC-FDB-001 | `POST /api/bookings` | Create a booking | Positive | Default | Valid | **201**, the booking, `Location`. GET at `Location` returns the same booking | `createsABooking` |
| TC-FDB-002 | `GET /api/bookings` | List all bookings | Positive | Two cabins with one booking each | None | **200**, both listed | `listsAllBookings` |
| TC-FDB-003 | `GET /api/bookings` | List one cabin's bookings | Positive | Two cabins with one booking each | `?cabinId=` first cabin | **200**, only its booking | `listsTheBookingsOfOneCabin` |
| TC-FDB-004 | `GET /api/bookings` | Filter by an unknown cabin | Edge | None | `?cabinId=` unknown | **200**, empty list | `filteringByAnUnknownCabinIsEmpty` |
| TC-FDB-005 | `PUT /api/bookings/{id}` | Change a booking | Positive | A booking exists | D+1 to D+5, 4 guests, new name and phone | **200** with new values. A later GET shows them | `updatesABooking` |
| TC-FDB-006 | `DELETE /api/bookings/{id}` | Cancel a booking | Positive | A booking exists | Its id | **204**, no body. A later GET returns 404 | `cancelsABooking` |
| TC-FDB-007 | `POST /api/bookings` | Overlap at the front desk | Edge | Booked D to D+3 | D+1 to D+4 | **201**. Allowed by design, so existing behaviour is protected | `frontDeskMayOverlapBookings` |
| TC-FDB-008 | `POST /api/bookings` | One invalid field | Negative | Default | [front-desk-booking-invalid-fields.csv](src/test/resources/testdata/front-desk-booking-invalid-fields.csv), 6 rows | **400** naming the field. Nothing created | `refusesAnInvalidField` |
| TC-FDB-009 | `POST /api/bookings` | Check-out not after check-in | Negative | Default | Check-out on D; on D-1 | **400** "Check-out must be after check-in". Nothing created | `refusesCheckOutNotAfterCheckIn` |
| TC-FDB-010 | `POST /api/bookings` | Date is not a date | Negative | Default | check-in "tomorrow" | **400** on `checkIn` | `refusesAnUnreadableDate` |
| TC-FDB-011 | `POST /api/bookings` | Unreadable JSON | Negative | None | `{ not json` | **400** "Malformed request body" | `refusesUnreadableJson` |
| TC-FDB-012 | `GET /api/bookings` | Filter is not a number | Negative | None | `?cabinId=abc` | **400** on `cabinId` | `nonNumericCabinFilterIs400` |
| TC-FDB-013 | `PUT /api/bookings/{id}` | Invalid change | Negative | A booking exists | 0 guests, check-out D+9 | **400** on `guests`. Booking unchanged | `anInvalidUpdateChangesNothing` |
| TC-FDB-014 | `POST /api/bookings` | Unknown cabin | Negative | None | Unknown `cabinId` | **404** naming the cabin | `creatingForAnUnknownCabinIs404` |
| TC-FDB-015 | `PUT /api/bookings/{id}` | Move to an unknown cabin | Negative | A booking exists | Unknown `cabinId` | **404** naming the cabin | `updatingToAnUnknownCabinIs404` |
| TC-FDB-016 | `GET`, `PUT`, `DELETE /api/bookings/{id}` | Unknown booking | Negative | Default | Unknown id | **404** naming the booking | `unknownBookingIs404` |
| TC-FDB-017 | `GET`, `PUT`, `DELETE /api/bookings/{id}` | Id is not a number | Negative | Default | Id `abc` | **400** on `id` | `nonNumericIdIs400` |

### Guest bookings (REQ-03, REQ-04): [GuestBookingApiTest](src/test/java/com/kakum/lodge/qa/tests/GuestBookingApiTest.java)

Endpoint: `POST /api/cabins/{cabinId}/bookings`, unless the row says GET.

| ID | Endpoint | Scenario | Type | Precondition | Request data | Expected result | Automated test |
|---|---|---|---|---|---|---|---|
| TC-GST-001 | POST | Book a cabin | Positive | Default | Valid | **201**, 3 nights at 900.00, total 2700.00, `Location`, key echoed, `Idempotent-Replayed: false` | `booksACabin` |
| TC-GST-002 | GET | Booking is visible afterwards | Positive | A guest booked | Cabin id | **200** at `Location` and in the cabin's list | `theBookingIsVisibleAfterwards` |
| TC-GST-003 | POST | Exactly full | Edge | Sleeps 4 | 4 guests | **201** | `acceptsAFullCabin` |
| TC-GST-004 | POST | One guest too many | Negative | Sleeps 4 | 5 guests | **400** on `guests`. Nothing created | `refusesOneGuestTooMany` |
| TC-GST-005 | POST | Longest name | Edge | Default | 100 characters | **201** | `acceptsTheLongestName` |
| TC-GST-006 | POST | Name too long | Negative | Default | 101 characters | **400** on `guestName` | `refusesATooLongName` |
| TC-GST-007 | POST | Shortest and longest key | Edge | Default | Keys of 8 and 64 characters | **201**, key echoed | `acceptsBoundaryKeys` |
| TC-GST-008 | POST | Check-in today | Edge | Default | Today to tomorrow (UTC) | **201** | `acceptsACheckInToday` |
| TC-GST-009 | POST | Check-in yesterday | Negative | Default | From yesterday (UTC), 3 nights | **400** on `checkIn` | `refusesAPastCheckIn` |
| TC-GST-010 | POST | One invalid field | Negative | Default | [guest-booking-invalid-fields.csv](src/test/resources/testdata/guest-booking-invalid-fields.csv), 9 rows | **400** naming the field. Nothing created | `refusesAnInvalidField` |
| TC-GST-011 | POST | Check-out not after check-in | Negative | Default | Check-out on D; on D-1 | **400** on `checkOut` | `refusesCheckOutNotAfterCheckIn` |
| TC-GST-012 | POST | No key | Negative | Default | No `Idempotency-Key` header | **400** on `Idempotency-Key`. Nothing created | `refusesAMissingKey` |
| TC-GST-013 | POST | Malformed key | Negative | Default | 7 characters; 65; with spaces; with `$` | **400** on `Idempotency-Key`. Nothing created | `refusesAMalformedKey` |
| TC-GST-014 | POST | Unreadable JSON | Negative | Default | `{ not json` | **400** "Malformed request body" | `refusesUnreadableJson` |
| TC-GST-015 | POST | Unknown cabin | Negative | None | Unknown cabin | **404** naming the cabin | `bookingAnUnknownCabinIs404` |
| TC-GST-016 | GET | List an unknown cabin | Negative | None | Unknown cabin | **404** naming the cabin | `listingAnUnknownCabinIs404` |
| TC-GST-017 | POST | Cabin id is not a number | Negative | None | Id `abc` | **400** on `cabinId` | `bookingANonNumericCabinIs400` |
| TC-GST-018 | GET | Cabin id is not a number | Negative | None | Id `abc` | **400** on `cabinId` | `listingANonNumericCabinIs400` |

### Retry safety (REQ-01): [RetrySafetyTest](src/test/java/com/kakum/lodge/qa/tests/RetrySafetyTest.java)

Endpoint: `POST /api/cabins/{cabinId}/bookings`.

| ID | Scenario | Type | Precondition | Request data | Expected result | Automated test |
|---|---|---|---|---|---|---|
| **TC-RTY-001** | **Same request sent again** | Positive | The first request succeeded | Same key, same body | **201** with the same id, `Location` and body, and `Idempotent-Replayed: true`. **One booking** and one history event exist | `retryWithSameKeyCreatesNoDuplicate` |
| TC-RTY-002 | 10 identical requests at once, 30 rounds | Edge | Default | Same key, same body | All **201** with one id. One booking per round | `simultaneousRetriesCreateOneBooking` |
| TC-RTY-003 | Key reused with another body | Negative | Key already used | D+10 to D+12, 1 guest | **409**, key already used. Nothing created | `sameKeyWithADifferentBodyIsRefused` |
| TC-RTY-004 | Key reused for another cabin | Negative | Key used for a different cabin | Same body | **409**, key already used. Nothing created | `sameKeyForADifferentCabinIsRefused` |
| TC-RTY-005 | Same stay with a new key | Negative | The stay is booked | New key, same body | **409**, already booked. One booking remains | `aNewKeyForTheSameStayIsRefused` |
| TC-RTY-006 | Retry after a refusal | Edge | Refused with 409, then the dates became free | Same key, same body | **201**, `Idempotent-Replayed: false` | `aRefusedRequestIsNotRemembered` |
| TC-RTY-007 | Retry after cancellation | Edge | Booked, then cancelled | Same key, same body | **201** replay. The booking is not brought back | `aRetryDoesNotReviveACancelledBooking` |

### Overlaps (REQ-02): [OverlapConflictTest](src/test/java/com/kakum/lodge/qa/tests/OverlapConflictTest.java)

Endpoint: `POST /api/cabins/{cabinId}/bookings`. "Booked" means a stay from D+10 to D+15.

| ID | Scenario | Type | Precondition | Request data | Expected result | Automated test |
|---|---|---|---|---|---|---|
| **TC-OVL-001** | **Overlapping stay** | Negative | Booked | D+12 to D+17 | **409**, already booked. **Only the first booking exists** | `overlappingBookingIsRejectedWith409` |
| TC-OVL-002 | Every kind of overlap | Negative | Booked | [overlapping-stays.csv](src/test/resources/testdata/overlapping-stays.csv), 6 rows | **409**. One booking remains | `everyKindOfOverlapIsRefused` |
| TC-OVL-003 | Same-day turnover | Edge | Booked | D+8 to D+10; D+15 to D+17 | **201** | `sameDayTurnoverIsAllowed` |
| TC-OVL-004 | Overlap with the front desk | Negative | Booked by the front desk | D+10 to D+15 | **409**. One booking remains | `overlapWithAFrontDeskBookingIsRefused` |
| TC-OVL-005 | Another cabin, same dates | Positive | A different cabin is booked | D+10 to D+15 | **201** | `otherCabinsAreNotAffected` |
| TC-OVL-006 | Dates freed by cancelling | Positive | Booked, then cancelled | D+10 to D+15 | **201** | `cancellingFreesTheDates` |
| TC-OVL-007 | 10 guests at once, 30 rounds | Edge | Default | Different keys, same one-night stay | One **201**, nine **409**. One booking per round | `simultaneousRequestsForSameDatesBookOnce` |

### Availability (REQ-03, REQ-04, REQ-06): [AvailabilityApiTest](src/test/java/com/kakum/lodge/qa/tests/AvailabilityApiTest.java)

Endpoint: `GET /api/cabins/{cabinId}/availability?checkIn=&checkOut=&guests=`.

| ID | Scenario | Type | Precondition | Request data | Expected result | Automated test |
|---|---|---|---|---|---|---|
| TC-AVL-001 | Free dates | Positive | Default | D to D+3, 3 guests | **200**, `available: true`, 3 nights at 900.00, total 2700.00 | `freeDatesAreAvailable` |
| TC-AVL-002 | Partly taken | Positive | Booked D+1 to D+3 | D to D+5 | **200**, `available: false`, `DATES_TAKEN`, nights D+1 and D+2 | `takenNightsAreListed` |
| TC-AVL-003 | Too many guests | Edge | Sleeps 4 | D to D+1, 5 guests | **200**, `available: false`, `OVER_CAPACITY` | `tooManyGuestsIsUnavailable` |
| TC-AVL-004 | Taken and too many guests | Edge | Booked D to D+1 | D to D+1, 5 guests | **200**, both reasons | `bothReasonsAreReported` |
| TC-AVL-005 | Guests left out | Positive | Default | D to D+1 | **200**, `available: true`, `guests: null` | `guestsIsOptional` |
| TC-AVL-006 | Quote equals charge (REQ-06) | Positive | Rate 333.33 | D to D+3, 3 guests, then book it | Both **999.99**, same nightly prices | `theQuoteIsThePriceCharged` |
| TC-AVL-007 | Safe and private | Positive | Booked D to D+1 | D to D+3 | **200** without guest name or phone. Nothing created | `checkingIsSafeAndPrivate` |
| TC-AVL-008 | Dates missing | Negative | Default | No parameters | **400** on `checkIn` and `checkOut` | `missingDatesAre400` |
| TC-AVL-009 | Invalid dates or guests | Negative | Default | Check-out on D; on D-1; check-in yesterday; 0 guests | **400** naming the field | `invalidQueryIs400` |
| TC-AVL-010 | Date is not a date | Negative | Default | check-in "tomorrow" | **400** on `checkIn` | `unreadableDateIs400` |
| TC-AVL-011 | Unknown cabin | Negative | None | Unknown cabin | **404** naming the cabin | `unknownCabinIs404` |
| TC-AVL-012 | Cabin id is not a number | Negative | None | Id `abc` | **400** on `cabinId` | `nonNumericCabinIs400` |

### Booking history (REQ-05, REQ-03, REQ-04): [BookingHistoryApiTest](src/test/java/com/kakum/lodge/qa/tests/BookingHistoryApiTest.java)

Endpoint: `GET /api/bookings/{id}/history`.

| ID | Scenario | Type | Precondition | Request data | Expected result | Automated test |
|---|---|---|---|---|---|---|
| TC-HIS-001 | Every change is kept | Positive | Front desk booking created, updated, cancelled | Its id | **200**, `CREATED`, `UPDATED`, `CANCELLED` in order, with the values at each step | `keepsEveryChangeAfterCancellation` |
| TC-HIS-002 | Guest booking is recorded | Positive | A guest booked | Its id | **200**, one `CREATED` event from `GUEST_APP` with price 2700.00 and the booking's time | `recordsAGuestBookingWithItsPrice` |
| TC-HIS-003 | Unknown booking | Negative | None | Unknown id | **404** naming the booking | `unknownBookingIs404` |
| TC-HIS-004 | Id is not a number | Negative | None | Id `abc` | **400** on `id` | `nonNumericIdIs400` |

### Published contract (REQ-03): [OpenApiContractTest](src/test/java/com/kakum/lodge/qa/tests/OpenApiContractTest.java)

| ID | Endpoint | Scenario | Type | Request data | Expected result | Automated test |
|---|---|---|---|---|---|---|
| TC-DOC-001 | `GET /v3/api-docs` | Endpoints are still published | Positive | [published-endpoints.csv](src/test/resources/testdata/published-endpoints.csv), 14 rows | **200**, each endpoint listed with its status codes | `documentsItsStatusCodes` |

## 6. Environment and tools

| Item | Used for |
|---|---|
| Postman, and Newman to run it from the command line | Exploring and sanity-checking the endpoints |
| Java 21, Maven, JUnit 6, REST Assured 7 | The automated suite |
| JSON Schema | The shape of every response body |
| Docker Compose | Starting the API and running the suite, the same way everywhere |
| GitHub Actions | Running everything on every push and pull request, daily, and on demand |
| Allure 3 | The report |

The API's address comes from the environment variable `API_BASE_URL` (default `http://localhost:8080`). There are
no secrets, because the API has no login.

**Run everything:** put the API's source in a folder next to this one, start Docker, then:

```powershell
docker compose up --build --exit-code-from tests
```

**Run one group** by tag, with the API already running:

```powershell
mvn test "-Dgroups=retry-safety"
```

Tags for type: `positive`, `negative`, `edge`. Tags for feature: `cabins`, `front-desk`, `guest-booking`,
`retry-safety`, `overlap`, `availability`, `history`, `contract`.

More ways to run it are in the [README](README.md).

## 7. Deliverables

| Deliverable | Where |
|---|---|
| Test plan | This file |
| Automated suite | [src/test](src/test) |
| Postman collection | [postman](postman) |
| Allure report and raw results | Artifacts of every pipeline run, `allure-report` and `test-results` |
| Defect log, rationale and known gaps | [TEST_NOTE.md](TEST_NOTE.md) |
