# Generic Integration Engine — End-to-End Documentation

## 1. What This Project Is

A microservices-based data integration platform that solves a real enterprise problem:
**companies constantly receive data from partners in different formats (CSV, XML, JSON, SOAP)
and need to validate it, transform it into a standard shape, and deliver it to internal
systems reliably — without losing records when something fails.**

This mirrors real insurance/enterprise integration work: a claims file from Partner A
looks nothing like a claims file from Partner B, but both need to end up in the same
internal system, validated and clean.

Commercial tools that do this (MuleSoft, Talend, Dell Boomi) cost a lot and are aimed
at non-developers. This project is a scaled-down version built from scratch to
demonstrate the same architectural thinking: async messaging, dynamic configuration,
retry/idempotency, and full auditability.

## 2. Problem It Solves (say this in the interview)

> "In my previous integration work with SOAP/XML/insurance systems, every new partner
> meant writing custom parsing and mapping code, redeploying, and hoping nothing broke
> downstream when a field was missing. This project generalizes that: a new partner
> integration becomes a **configuration change** (a mapping profile row in the
> database), not a code change. And if a record fails validation or a downstream API
> is briefly down, it's captured and retried instead of silently lost."

## 3. Architecture

```
                 ┌─────────────────┐
  CSV/XML/JSON──▶│ Ingestion Svc    │──publish──▶ Kafka: raw-payloads-topic
  SOAP/TXT       │ (validate shape) │
                 └─────────────────┘
                                                        │
                                                        ▼
                 ┌──────────────────────────────────────────────┐
                 │ Transformation Service                        │
                 │  1. Convert format → flat map                 │
                 │  2. Apply dynamic field mapping (from Postgres)│
                 │  3. Run validation/business rules              │
                 │  4. Build canonical JSON                       │
                 │  → success → transformed-records-topic         │
                 │  → failure → error queue (Postgres)             │
                 └──────────────────────────────────────────────┘
                                                        │
                                                        ▼
                 ┌──────────────────────────────────────────────┐
                 │ Routing Service                                │
                 │  - Redis idempotency check (skip duplicates)   │
                 │  - Deliver to downstream REST API                │
                 │  - Resilience4j retry w/ exponential backoff    │
                 │  → publishes audit events                       │
                 └──────────────────────────────────────────────┘
                                                        │
                                                        ▼
                 ┌──────────────────────────────────────────────┐
                 │ Audit Service                                  │
                 │  - Consumes audit-events-topic                 │
                 │  - Persists to Postgres                         │
                 │  - Serves dashboard REST APIs                   │
                 └──────────────────────────────────────────────┘
                                                        │
                                                        ▼
                                              React Dashboard (:3000)
```

Each box is an independently deployable Spring Boot service, its own Docker container,
communicating asynchronously through Kafka (not direct HTTP calls between services —
this is the key architectural decision, explained in section 6).

## 4. Tech Stack & Why Each Piece Was Chosen

| Technology | Role | Why this, not an alternative |
|---|---|---|
| **Spring Boot** | Each microservice | Industry standard for Java enterprise services; fast REST + DI setup |
| **Apache Kafka** | Async messaging between services | Decouples services — if Routing Service is down, records queue up in Kafka instead of ingestion failing. Also gives replay capability. |
| **PostgreSQL** | Mapping profiles, error queue, audit log | Relational data with clear schema (profiles, logs); ACID guarantees matter for audit trail |
| **Redis** | Idempotency cache in Routing Service | Sub-millisecond lookups; TTL support means "already delivered" markers expire automatically |
| **Resilience4j** | Retry logic on downstream calls | Lightweight, annotation-based, doesn't require a service mesh like Istio for a project this size |
| **Docker + docker-compose** | Local orchestration of 7 containers | Reproducible environment; one command boots the whole system |
| **React** | Dashboard | Live polling UI to visualize the pipeline; simple SPA, no need for SSR here |

## 5. Services in Detail

### 5.1 Ingestion Service (port 8081)
- Accepts files (`POST /api/v1/ingest/file`) or raw payloads (`POST /api/v1/ingest/payload`)
- Does **structural** validation only (does the content look like valid JSON/XML? is it
  not empty?) — deep business validation is deliberately deferred to Transformation Service,
  keeping Ingestion Service fast and stateless
- Wraps the payload in a `RawPayload` envelope with a generated `recordId` (UUID) and
  publishes it to Kafka
- **Batch CSV/TXT handling**: a multi-row CSV file is split into one `RawPayload` per
  data row (each with its own `recordId` and header+single-row CSV content), so a
  100-row file becomes 100 independent records flowing through the pipeline in parallel
  — not one record with 99 rows silently dropped. The split uses a real CSV parser
  (`CsvMapper`), so quoted fields containing commas are handled correctly, not naive
  line-splitting.

### 5.2 Transformation Service (port 8082) — the core of the engine
- Consumes `raw-payloads-topic`
- **Format conversion**: `FormatConverterService` turns CSV/XML/JSON into a common flat
  `Map<String,String>` using dot notation for nesting (e.g. `customer.name`) — this is
  what lets the mapping engine treat every input format identically
- **Dynamic field mapping**: looks up a `MappingProfile` row in Postgres by name, applies
  its `fieldMappingJson` to translate source field names to canonical target field names.
  *This is the "dynamic" part — onboarding a new partner is a database insert, not a
  deployment.*
- **Validation**: applies `validationRulesJson` rules (`required`, `date`, `numeric`,
  `regex:<pattern>`) per field
- On success → publishes canonical JSON to `transformed-records-topic`
- On failure → writes a `FailedRecord` to the `failed_record` table (the error queue)
  instead of dropping the message, and acknowledges the Kafka offset so one bad record
  doesn't block the whole partition

### 5.3 Routing Service (port 8083)
- Consumes `transformed-records-topic`
- **Idempotency check**: before calling the downstream API, checks Redis for
  `delivered:<recordId>`. If Kafka redelivers a message (e.g. after a consumer crash
  before the offset commit), the record isn't sent twice.
- **Delivery**: calls the downstream REST endpoint (configured per mapping profile in
  `application.yml`) using Spring WebClient
- **Retry**: `@Retry(name = "downstreamDelivery")` from Resilience4j retries transient
  failures (5xx, timeouts) with exponential backoff (2s → 4s → 8s, 4 attempts)
- Publishes an `AuditEvent` (DELIVERED / FAILED / SKIPPED_DUPLICATE) to `audit-events-topic`

### 5.4 Audit Service (port 8084)
- Consumes `audit-events-topic`, persists every event to the `audit_log` table
- Exposes REST endpoints the dashboard polls: `/summary` (counts by status),
  `/logs` (full trail), `/logs/record/{id}` (trace one record's journey)

### 5.5 Frontend Dashboard (port 3000)
- Upload form → calls Ingestion Service directly
- Polls Audit Service every 4 seconds, renders summary cards + a live log table

## 6. Key Design Decisions (interview gold — be ready to explain trade-offs)

**Why Kafka instead of services calling each other directly over REST?**
Direct REST calls create tight coupling — if Routing Service is down, Transformation
Service's calls would fail or block. With Kafka, Transformation Service just publishes
and moves on; messages queue up until Routing Service is back. It also means adding a
5th service that needs the same data (e.g. a future analytics service) just means adding
a new consumer group — no changes to existing services.

**Why store mapping rules in the database instead of Java code?**
So a new partner integration doesn't require a code change + redeploy. A business
analyst (or an admin UI, if built) could theoretically add a mapping profile without a
developer touching the codebase.

**Why manual Kafka offset commits (`ENABLE_AUTO_COMMIT_CONFIG = false`) with
`acknowledge()` called even on failure?**
If a record fails transformation, we still commit the offset (after saving it to the
error queue) — otherwise Kafka would redeliver the same bad record forever, blocking the
partition. The error queue is the safety net, not offset replay.

**Why Redis for idempotency instead of a "delivered" flag in Postgres?**
Speed and simplicity — a TTL-based key lookup is a single Redis round-trip, versus a
DB read/write on every single delivery. Also naturally self-cleans after 24 hours.

## 7. Database Schema

```sql
-- transformation-service
mapping_profile (
  profile_name        VARCHAR PRIMARY KEY,
  source_format        VARCHAR,
  target_format         VARCHAR,
  field_mapping_json    TEXT,
  validation_rules_json TEXT,
  active                 BOOLEAN,
  description            VARCHAR
)

failed_record (
  record_id        VARCHAR PRIMARY KEY,
  source_system     VARCHAR,
  mapping_profile    VARCHAR,
  stage_failed        VARCHAR,   -- CONVERSION | MAPPING | VALIDATION
  original_content    TEXT,
  error_message        TEXT,
  retry_count           INT,
  status                 VARCHAR,   -- PENDING | RETRYING | RESOLVED | DEAD_LETTER
  failed_at              TIMESTAMP,
  last_retry_at          TIMESTAMP
)

-- audit-service
audit_log (
  id             BIGSERIAL PRIMARY KEY,
  record_id       VARCHAR,
  source_system    VARCHAR,
  mapping_profile   VARCHAR,
  stage              VARCHAR,   -- INGESTION | TRANSFORMATION | ROUTING
  status              VARCHAR,   -- RECEIVED | TRANSFORMED | DELIVERED | FAILED
  detail               TEXT,
  recorded_at           TIMESTAMP
)
```

Both services use `ddl-auto: update`, so tables are created automatically on first
startup — no manual migration needed for the demo (though for a real production system
you'd use Flyway/Liquibase instead, which is worth mentioning as a known simplification).

## 8. API Reference

| Method | Endpoint | Service | Purpose |
|---|---|---|---|
| POST | `/api/v1/ingest/file` | Ingestion :8081 | Upload a file for processing |
| POST | `/api/v1/ingest/payload` | Ingestion :8081 | Push a raw payload |
| GET/POST/PUT/DELETE | `/api/v1/mapping-profiles` | Transformation :8082 | Manage mapping profiles |
| GET | `/api/v1/error-queue` | Transformation :8082 | View pending failed records |
| POST | `/api/v1/error-queue/{id}/retry` | Transformation :8082 | Mark a record for retry |
| GET | `/api/v1/routing/targets` | Routing :8083 | View configured downstream endpoints |
| GET | `/api/v1/audit/summary` | Audit :8084 | Dashboard counts by status |
| GET | `/api/v1/audit/logs` | Audit :8084 | Full audit trail |
| GET | `/api/v1/audit/logs/record/{id}` | Audit :8084 | Trace one record's full journey |

A ready-to-import Postman collection is in `postman/integration-engine.postman_collection.json`.

## 9. Running the Project

```bash
docker-compose up --build
```

Then seed a mapping profile and upload a sample file — full walkthrough in `README.md`.
Sample test files are in `samples/`.

## 10. Testing

Unit tests cover the core transformation logic (the part with actual business logic
worth testing):
- `FormatConverterServiceTest` — CSV/JSON/XML → flat map conversion, and the reverse
- `FieldMappingServiceTest` — dynamic mapping application
- `ValidationServiceTest` — required/date/numeric/regex rule enforcement

Run with:
```bash
cd transformation-service && mvn test
```

A GitHub Actions workflow (`.github/workflows/build.yml`) runs these tests plus a full
build of every service and the frontend on every push.

## 11. Known Limitations (be upfront about these — it shows maturity, not weakness)

- **SOAP is treated as generic XML** — a real SOAP integration would need envelope/header
  unwrapping (`<soap:Envelope><soap:Body>...`). Noted as a stretch goal.
- **No authentication/authorization** on any service — fine for a portfolio demo, but in
  production you'd add JWT validation (ideally at an API Gateway layer) before requests
  reach any service.
- **No database migrations tool** (Flyway/Liquibase) — using Hibernate `ddl-auto:update`
  for simplicity, which is not safe for production schema changes.
- **Routing targets are static config**, not a database table — a "Phase 3" improvement
  noted in the README would make this editable from the dashboard.

## 12. What I'd Build Next (Phase 3 ideas, shows forward thinking)

- SOAP envelope unwrapping in `FormatConverterService`
- A Scheduler Service that polls an SFTP folder on a cron schedule (a common real
  insurance-integration pattern — "batch file drops overnight")
- Spring Cloud Gateway + Eureka for a proper API gateway/service discovery layer
- Kubernetes manifests as an alternative to docker-compose for production deployment
- Move routing targets into Postgres, editable via the dashboard
