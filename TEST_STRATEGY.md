# Kakum Lodge booking API: test strategy

## 1. Purpose

Prove, automatically and on every push, that the booking API keeps its promises:

1. a repeated create request **never** makes a second booking;
2. an overlapping guest booking is **always** refused;
3. every endpoint behaves the way its OpenAPI contract says.

The suite is **black box**: it only talks HTTP to a running API. The API's source is never modified.

## 2. The two tests that matter most

| Guarantee | Test that proves it | What it checks |
|---|---|---|
| **Create is safe under retry** | `RetrySafetyTest.retryWithSameKeyCreatesNoDuplicate` | Sends the same request twice with one `Idempotency-Key`. Both answers are `201` with the same id, `Location` and body. The second has `Idempotent-Replayed: true`. The cabin then holds exactly **one** booking with exactly **one** history event |
| **Overlapping booking is rejected** | `OverlapConflictTest.overlappingBookingIsRejectedWith409` | Books a stay, then requests an overlapping one with a new key. The answer is `409` in the contract's error shape, and the cabin still holds only the first booking |

Both also have a concurrent version: `RetrySafetyTest.simultaneousRetriesCreateOneBooking` and
`OverlapConflictTest.simultaneousRequestsForSameDatesBookOnce`.

## 3. Tools

| Tool | Used for |
|---|---|
| Postman (Newman to run it from the command line) | Exploring and sanity-checking the endpoints |
| REST Assured + JUnit | The automated suite that runs in the pipeline |
| JSON Schema | Checking the shape of every response body |
| Allure | The report for the manager |
| Docker Compose | Running the API and the suite together, the same way locally and in CI |
| GitHub Actions | Running everything on every push |

## 4. Endpoints in scope

| # | Method and path | Success | Errors to cover |
|---|---|---|---|
| 1 | `GET /api/cabins` | 200 | none documented |
| 2 | `GET /api/cabins/{id}` | 200 | 400, 404 |
| 3 | `POST /api/cabins` | 201 + `Location` | 400 |
| 4 | `PUT /api/cabins/{id}` | 200 | 400, 404 |
| 5 | `DELETE /api/cabins/{id}` | 204 | 400, 404 |
| 6 | `GET /api/bookings` (optional `?cabinId=`) | 200 | 400 |
| 7 | `GET /api/bookings/{id}` | 200 | 400, 404 |
| 8 | `POST /api/bookings` | 201 + `Location` | 400, 404 |
| 9 | `PUT /api/bookings/{id}` | 200 | 400, 404 |
| 10 | `DELETE /api/bookings/{id}` | 204 | 400, 404 |
| 11 | `POST /api/cabins/{cabinId}/bookings` | 201 + `Location`, `Idempotency-Key`, `Idempotent-Replayed` | 400, 404, 409 |
| 12 | `GET /api/cabins/{cabinId}/bookings` | 200 | 400, 404 |
| 13 | `GET /api/cabins/{cabinId}/availability` | 200 | 400, 404 |
| 14 | `GET /api/bookings/{id}/history` | 200 | 400, 404 |

**Out of scope:** load testing, security testing (the API has no authentication), Swagger UI, and
data surviving a restart (storage is in memory by design).

## 5. Scenarios

Dates are relative: **D** is 60 days from today. Unless stated, the cabin is a new one that sleeps 4
at 900.00 a night, and the request is otherwise valid.

### Cabins: `CabinApiTest`

| Scenario | Expected |
|---|---|
| Create, then follow `Location` | 201, then 200 with the same cabin |
| Create with the smallest valid values (sleeps 1, rate 0) | 201 |
| List, fetch, update, delete | 200, 200, 200 (change persists), 204 with no body (then 404) |
| Blank name, sleeps 0, negative rate, missing rate | 400 naming the field |
| Several invalid fields at once | 400 naming all of them |
| Unreadable JSON | 400 |
| Invalid update | 400, cabin unchanged |
| Unknown id: GET, PUT, DELETE | 404 |
| Non-numeric id: GET, PUT, DELETE | 400 |

### Front desk bookings: `FrontDeskBookingApiTest`

| Scenario | Expected |
|---|---|
| Create, then follow `Location` | 201, then 200 with the same booking |
| List all, list for one cabin, fetch, update, cancel | 200, 200 (only that cabin), 200, 200, 204 (then 404) |
| List for a cabin that does not exist | 200 with `[]` |
| Missing dates, 0 guests, blank name, blank phone | 400 naming the field |
| Check-out on or before check-in | 400 |
| Unreadable date, unreadable JSON, non-numeric `cabinId` filter | 400 |
| Unknown cabin on create and on update | 404 |
| Unknown booking: GET, PUT, DELETE | 404 |
| Non-numeric id: GET, PUT, DELETE | 400 |
| Overlapping front desk bookings | 201. **Allowed by design**, so this pins the existing contract |

### Guest bookings: `GuestBookingApiTest`

| Scenario | Expected |
|---|---|
| Book D to D+3 for 3 guests | 201, full body: 3 nights at 900.00, total 2700.00, three headers |
| Follow `Location`; list the cabin's bookings | 200 with the same booking |
| Exactly as many guests as the cabin sleeps; one more | 201; 400 on `guests` |
| Each invalid field, including past check-in and bad phone | 400 naming the field |
| Guest name of 100 and 101 characters | 201; 400 |
| Key missing; 7 characters; 65 characters; illegal characters | 400 on `Idempotency-Key` |
| Key of exactly 8 and exactly 64 characters | 201 |
| Unreadable JSON; non-numeric cabin id; unknown cabin | 400; 400; 404 |

### Retry safety: `RetrySafetyTest`

| Scenario | Expected |
|---|---|
| **Same key, same body** | Same 201 replayed, one booking |
| 10 simultaneous requests, same key (repeated 30 times) | All 201 with one id, one booking each time |
| Same key, different body; same key, different cabin | 409, nothing created |
| New key, same dates | 409, nothing created |
| Refused request retried after the dates become free | 201 (a failure is not remembered) |
| Retry after the booking was cancelled | 201 replay, booking is not brought back |

### Overlaps: `OverlapConflictTest`

The existing stay is D+10 to D+15.

| Scenario | Expected |
|---|---|
| **D+12 to D+17** | 409, one booking remains |
| Same dates; overlapping the start; inside; around; first night only; last night only | 409 |
| Ends on D+10; starts on D+15 (same-day turnover) | 201 |
| Overlap with a front desk booking | 409 |
| Same dates, different cabin | 201 |
| Dates freed by a cancellation | 201 |
| 10 simultaneous requests, different keys, same dates (repeated 30 times) | One 201, nine 409, one booking each time |

### Availability: `AvailabilityApiTest`

| Scenario | Expected |
|---|---|
| Free dates | 200, `available: true`, price per night and total |
| Partly taken | 200, `available: false`, `DATES_TAKEN`, exactly the taken nights |
| Too many guests; too many guests and taken | 200, `OVER_CAPACITY`; both reasons |
| `guests` left out | 200, capacity not checked |
| Quote compared with the price then charged | Equal |
| Checking creates nothing and shows no guest details | No booking, no name or phone |
| Missing or invalid dates or guests; non-numeric cabin id; unknown cabin | 400; 400; 404 |

### History: `BookingHistoryApiTest`

| Scenario | Expected |
|---|---|
| Front desk create, update, cancel | 200, three events in order, still there after cancelling |
| Guest booking | One `CREATED` event, source `GUEST_APP`, with the price and time of the booking |
| Unknown booking; non-numeric id | 404; 400 |

### Published contract: `OpenApiContractTest`

The live `/v3/api-docs` still documents all 14 operations with the status codes in section 4.

## 6. How responses are checked

* **Status code and headers**, including `Content-Type` and `Location`.
* **Shape**, with a JSON Schema per response. The API's own OpenAPI schemas mark no response field as
  required, so a missing field would pass them. Ours require every field the contract lists.
* **Values** of every field in the scenario, not only that a field exists.
* **State after the call**: a refused request must also have created nothing.
* **New fields are allowed.** Seasonal pricing may add some, and that must not break unrelated tests.

## 7. Test data and independence

* Every test creates its own cabin and removes it with its bookings afterwards. Tests can run in any
  order, alone or repeatedly against the same API.
* No test depends on the seeded cabins or bookings.
* Dates are calculated from today, so the suite does not expire.

## 8. Running it

```powershell
docker compose up --build --exit-code-from tests
```

See [README.md](README.md) for other ways to run it.

## 9. Pass and fail rules

* Any failed test fails the build. There are no automatic retries and no ignored failures.
* A confirmed API defect is recorded in [TEST_NOTE.md](TEST_NOTE.md). Tests are not weakened to hide it.
