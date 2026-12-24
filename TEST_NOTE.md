# Test note and rationale

## Result

**131 tests (77 test cases), all passing** against API commit `4722616`, plus a Postman run of 38 requests and 93
checks with no failures. The retry-safety guarantee and the conflict check both hold today.

The full Allure report is published by every pipeline run as the `allure-report` artifact. Screenshots:

* [All tests passing](docs/images/allure-all-passing.jpg) against the real API.
* [Failure detail](docs/images/allure-failure-detail.jpg) from a deliberately broken copy of the API.

## Can these tests actually fail?

A passing suite proves little unless it fails when the API is wrong. I ran it against throwaway copies of
the API, each with one thing changed. The API repository itself was not touched.

| Change made to the copy | Expected | Result |
|---|---|---|
| Retries no longer recognised, and no overlap check behind them | Fail | 16 tests failed, including `retryWithSameKeyCreatesNoDuplicate` |
| Overlap check removed | Fail | 11 tests failed, including `overlappingBookingIsRejectedWith409` |
| Error field `fields` renamed to `errors` | Fail | 83 tests failed |
| Lock around booking removed | Fail | Both concurrency tests failed |
| A new field added to the booking response | **Pass** | All 131 passed |

The lock check changed the suite. My first concurrency tests **passed** without the lock, because
REST Assured does too much work per request for ten requests to really collide. They now use Java's own HTTP
client and repeat the race 30 times. After that, both tests caught the missing lock in 8 out of 8 runs in
Docker, and again after the final changes. A race can only ever be caught with high probability, not certainty.

## Why it is built this way

* **Black box, over real HTTP.** The API's own tests mostly call it inside the same process. This suite tests
  what the front desk and the guest app really talk to.
* **Own schemas instead of the OpenAPI ones.** The API's OpenAPI response schemas mark no field as required, so
  an empty `{}` would pass them. Ours require every contracted field and allow extra ones, so seasonal
  pricing can add fields without breaking unrelated tests.
* **Error messages are checked.** Clients show them to people. For a 400 the tests check the message and the reason
  given for each field. For a 409 they check the key phrase.
* **IDs link plan, code and report.** Every test's name starts with its `TC-` ID from the test plan, so a failure in
  the report leads straight to the scenario.
* **Tags and CSV files.** Tags run one feature or type at a time. Larger data tables are CSV files, so a case can be
  added without touching Java.
* **One cabin per test.** No test can disturb another, so test classes run side by side and in any order.
* **State is checked, not only the answer.** A refused booking must also leave nothing behind.
* **No automatic retries of failed tests.** A test that passes the second time would hide exactly the kind of
  timing fault we are looking for.

## Findings in the API

None of these breaks a guarantee in the brief, so no test fails because of them. They are for the API's
developers to decide on.

| # | Finding | How to see it | Impact |
|---|---|---|---|
| 1 | **Length of stay has no limit** | `GET /api/cabins/1/availability?checkIn=2027-01-01&checkOut=3027-01-01` returns 200 and 13.5 MB | One cheap request makes the server do a lot of work |
| 2 | **Deleting a cabin leaves its bookings behind** | Book a cabin, delete it, then `GET /api/bookings?cabinId=` still lists the booking | A guest holds a booking for a cabin that no longer exists |
| 3 | **Some errors do not use the shared error format** | An unknown URL (404), `PATCH /api/cabins/1` (405) and a `text/plain` body (415) have `path` but no `message` or `fields` | The API description says errors *always* use one format. Clients relying on that can break |
| 4 | **The contract does not say `sleeps` and `guests` are required** | `POST /api/cabins` without `sleeps`, or `POST /api/bookings` without `guests`, returns 400 "Malformed request body" | The OpenAPI description lists neither as required, and the message is misleading |
| 5 | **The front desk can exceed a cabin's capacity** | `POST /api/bookings` with 99 guests for a cabin that sleeps 2 returns 201 | Possibly intended, as with overlaps, but not documented |

## What is not covered

* **Several API servers at once.** The lock works within one server only, as the API's own notes say.
* **Restarts.** Data is in memory, so bookings and idempotency keys are lost.
* **Time zones.** The tests use UTC, like the API in Docker. An API on a server in another time zone could disagree
  about "today" around midnight.
* **Empty history for bookings made before history existed.** Only the seeded bookings show it, and tests do
  not rely on seeded data.
* **Load, security and Swagger UI.** Out of scope.
* **A push to the API repository does not start this pipeline.** That needs a workflow in the API
  repository, which this lab does not allow changing. A daily run and a manual run for any API branch
  cover the gap until then.
