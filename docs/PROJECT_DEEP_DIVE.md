# Project Deep Dive — How to Really Understand and Explain This

The `INTERVIEW_QUESTIONS.md` doc gives you prepared answers. This doc is different —
it's meant to build the actual understanding underneath those answers, so if someone
asks something you didn't prepare for, you can reason it out instead of freezing.

Read this like a story: follow one record through the entire system, start to finish.

---

## Part 1: The story of one CSV row, start to finish

Let's trace exactly what happens to this one row:
```
PolicyNo,CustomerName,DOB,ClaimAmount
POL-123456,John Doe,1990-05-14,2500.00
```

### Step 1 — It arrives at Ingestion Service
You upload the file to `POST /api/v1/ingest/file`. The controller
(`IngestionController.java`) sees the format is `CSV`, so it calls `splitCsvRows()`
instead of treating the whole file as one blob. That method uses Jackson's `CsvMapper`
to properly parse the file (handling quoted fields, commas inside values, etc — not
just splitting on newlines, which would break on messy real-world data).

For this one-row file, it produces exactly one entry: a string containing the header
line plus this one data row.

### Step 2 — It gets wrapped and validated (shallow check only)
`IngestionProducerService.validate()` wraps that CSV string into a `RawPayload` object:
- generates a random UUID as `recordId` — this ID follows the record through the
  *entire* system, so you can trace it end-to-end later in the audit log
- checks the content isn't empty and roughly matches the declared format

This is deliberately a **shallow** check. It's not verifying the policy number format
or checking the date is valid — that's not Ingestion Service's job. Why? Because
Ingestion Service doesn't know the business rules for every partner — those rules
live in the mapping profile, which Transformation Service owns. Ingestion Service's
only job is: "does this look roughly like what you said it was, and can I hand it off
reliably?"

### Step 3 — It's published to Kafka
`kafkaTemplate.send(rawPayloadsTopic, payload.getRecordId(), json)` — this publishes
the RawPayload (as a JSON string) to the `raw-payloads-topic`. The `recordId` is used
as the Kafka message **key**, which matters: Kafka guarantees that messages with the
same key always go to the same partition, in order. (In this project every record has
a unique key so this doesn't matter much yet — but if you later keyed by, say,
`policyNumber` instead, all records for one policy would process in order on the same
partition. Good thing to mention if asked about ordering.)

At this point, Ingestion Service's job is **done**. It doesn't wait around to see what
happens next. It already returned an HTTP 202 Accepted to whoever uploaded the file.
This is the whole point of the async design — Ingestion Service doesn't care if
Transformation Service is slow, down, or backed up. The message just waits in Kafka.

### Step 4 — Transformation Service picks it up
`TransformationConsumerService.consume()` is `@KafkaListener`-annotated on
`raw-payloads-topic`, so Spring Kafka automatically calls this method whenever a new
message arrives (running continuously in the background, not triggered by a request).

Four things happen in order, and this is the part worth understanding really well:

**4a. Look up the mapping profile.**
`mappingProfileRepository.findById(payload.getMappingProfile())` — fetches the
`partnerA-claims-v1` row from Postgres. This row contains two JSON blobs:
`fieldMappingJson` (how to rename fields) and `validationRulesJson` (what rules apply).
This is the "dynamic" part of the whole project — if this row didn't exist or was
different, the exact same code would process the file completely differently. Nothing
about *how* to map Partner A's fields is hardcoded in Java anywhere.

**4b. Convert format → flat map.**
`FormatConverterService.toFlatMap(content, "CSV")` turns the CSV row into:
```
{"PolicyNo": "POL-123456", "CustomerName": "John Doe", "DOB": "1990-05-14", "ClaimAmount": "2500.00"}
```
Internally, this uses Jackson to parse the CSV into a tree structure, then recursively
walks it (`flatten()` method) turning nested structure into dot-notation keys. This
exact same flattening logic is reused for XML and JSON too — that's *why* it's a
"generic" engine: whatever format comes in, it becomes the same shape of data
(`Map<String,String>`) before mapping happens. The mapping/validation code downstream
never needs to know or care whether the original file was CSV, XML, or JSON.

**4c. Apply the mapping.**
`FieldMappingService.applyMapping()` reads the profile's `fieldMappingJson`:
```json
{"PolicyNo":"policy_number", "CustomerName":"customer.full_name", ...}
```
and produces:
```
{"policy_number": "POL-123456", "customer.full_name": "John Doe", ...}
```
It's a simple loop: for every entry in the mapping dictionary, if the source flat map
has that key, put it in the output under the new name. Any source field *not* in the
dictionary gets silently dropped — this is intentional (you only want fields you've
explicitly decided matter in your canonical schema, not whatever random extra columns
a partner happens to include).

**4d. Validate.**
`ValidationService.validate()` reads `validationRulesJson`:
```json
{"policy_number":"required|regex:^POL-[0-9]{6}$", "customer.date_of_birth":"required|date", ...}
```
For each field, it splits the rule string on `|` and checks each piece
(`required`, `date`, `numeric`, or `regex:<pattern>`). If anything fails, it collects
all the error messages and the record is rejected — it does NOT stop at the first
error, it collects everything wrong so whoever investigates sees the full picture at
once.

**If validation passes:** the flat map gets turned back into nested JSON
(`unflatten()` — reverses the dot-notation back into `{"customer": {"full_name": ...}}`)
and published to `transformed-records-topic`.

**If validation fails:** a `FailedRecord` is saved to Postgres's `failed_record` table
with the specific error message, and the Kafka offset is still acknowledged (so this
one bad record doesn't block every record behind it in the queue). This is the error
queue — the record isn't lost, it's parked somewhere a human (or an automated retry
job) can look at it later.

### Step 5 — Routing Service picks up the transformed record
`RoutingConsumerService.consume()` listens on `transformed-records-topic`.

**5a. Idempotency check.** Before doing anything, it asks Redis: "have I already
delivered this exact recordId?" (`deliveryService.alreadyDelivered()`, checking for key
`delivered:<recordId>`). If yes, it skips delivery entirely and just logs
`SKIPPED_DUPLICATE`. This protects against a scenario where Kafka redelivers a message
— say the service crashed right after successfully calling the downstream API but
before committing its Kafka offset. Without this check, the same claim could be
submitted to the partner twice.

**5b. Delivery with retry.** `DeliveryService.deliver()` is annotated
`@Retry(name = "downstreamDelivery")` — this is Resilience4j intercepting the method
call. If the downstream POST throws an exception (timeout, 5xx error), Resilience4j
automatically retries the whole method up to 4 times, waiting 2s, then 4s, then 8s
between attempts (exponential backoff — configured in `application.yml`, not
hardcoded in Java). You didn't write a for-loop with try/catch; the annotation handles
it.

**5c. Mark as delivered.** Only *after* a successful response does it set the Redis key
`delivered:<recordId>` with a 24-hour expiry.

**5d. Publish audit event.** Either way — success or failure — an `AuditEvent` is built
and published to `audit-events-topic`, recording exactly what happened.

### Step 6 — Audit Service persists the trail
`AuditConsumerService.consume()` listens on `audit-events-topic` and simply saves every
event into the `audit_log` table in Postgres.

### Step 7 — You see it on the dashboard
The React frontend polls `GET /api/v1/audit/summary` and `GET /api/v1/audit/logs` every
4 seconds and re-renders. Nothing pushed — it's simple polling, not WebSockets. That's
a deliberate simplicity choice for a project this size (worth mentioning if asked "why
not real-time updates" — you'd say WebSockets/SSE would be the next step, but polling
every 4s is more than good enough for a demo and much simpler to build correctly).

---

## Part 2: The three ideas that make this "an integration engine" and not just a CRUD app

If someone asks "what's actually interesting about this project," these are the three
things to point to:

**1. Configuration over code.** The entire behavior for a partner — how to rename their
fields, what's required, what format their policy numbers follow — lives in one
database row (`MappingProfile`), not in Java code. You could add a `partnerB-claims-v1`
profile with completely different rules right now, with zero code changes or
redeployment. That's the difference between "I wrote code that handles CSV files" and
"I built a system that can be configured to handle *any* partner's CSV files."

**2. Nothing is ever silently lost.** Trace every failure path:
   - Bad structural data at ingestion → rejected with a clear reason, HTTP 400
   - Fails mapping/validation → goes to the error queue table, not deleted
   - Downstream API is briefly down → retried automatically with backoff
   - Downstream API stays down after retries → logged as FAILED in the audit trail
   - Kafka redelivers a message after a crash → idempotency check prevents duplicate
     delivery, but the record is still accounted for

   There is no code path in this system where a record just vanishes without a trace.
   That's the actual "enterprise-grade" property here — not the tech stack, but this
   guarantee.

**3. Services fail independently, not together.** Because Kafka sits between every
service instead of direct calls, you can kill Routing Service entirely and Ingestion
and Transformation keep working fine — messages just pile up in
`transformed-records-topic` until Routing Service comes back and catches up. Try
explaining what would happen in a monolith or in a system using direct REST calls
between services if the "delivery" component went down — that's the contrast that
makes this design choice make sense.

---

## Part 3: Things to physically point at during a live demo

If you're screen-sharing this in an interview, here's a good order to show it:

1. **Show the dashboard empty** — "nothing's happened yet"
2. **Upload `sample-claims-batch.csv`** (4 rows) — "watch this, each row becomes its
   own independent record"
3. **Point at the audit log filling in** — "you can see RECEIVED, then TRANSFORMED,
   then DELIVERED for each one — that's the full trip through Kafka"
4. **Upload `sample-claim-invalid.csv`** — "this one has a bad policy number, watch what
   happens" — then show `curl localhost:8082/api/v1/error-queue` — "it didn't just
   disappear, it's sitting here with the exact validation error"
5. **Open `mapping_profile` table conceptually** (or just show the curl POST you used
   to create it) — "this JSON dictionary is the entire configuration for how Partner
   A's data gets processed — no code was written for Partner A specifically"
6. **If you're feeling bold**, kill the routing-service container live
   (`docker compose stop routing-service`) and upload another file — show that
   Ingestion and Transformation still work fine, the record just sits in
   `transformed-records-topic` waiting. Then restart routing-service
   (`docker compose start routing-service`) and watch it catch up. This is the single
   best demonstration of *why* the architecture is built this way, if you have time
   for it.

---

## Part 4: If you get a question you genuinely don't know

Don't bluff. The strongest version of "I don't know" in an interview is:
> "I haven't implemented that, but here's how I'd think about it: [reason through it
> out loud using what you do know about the system]."

For example, if asked "how would you handle schema evolution — what if Partner A adds
a new field next year?":
> "Since the mapping is just a JSON dictionary in the database, I'd add the new
> source-to-target mapping to their profile's `fieldMappingJson`. The bigger question
> is whether the *canonical* schema needs a new field too, which would mean touching
> the downstream consumer's contract — that's a versioning conversation, not just a
> config change. I don't have a version field on `MappingProfile` right now, which is
> a gap — I'd add one so old and new profile versions could coexist during a rollout."

That answer shows you understand the system well enough to reason about something you
never explicitly built. That's worth more than any memorized answer.
