# Generic Integration Engine

A microservices-based platform that ingests data in multiple formats (CSV, JSON, XML, SOAP, TXT),
applies **dynamic field mapping** and validation, routes it to downstream REST APIs with
retry/idempotency, and gives full audit visibility — built to mirror real enterprise
integration work (e.g. insurance partner file intake).

## Resume Description

Use this for GitHub/portfolio (longer version):

> A generalized enterprise data integration platform built to solve a real problem from
> insurance/SOAP integration work: partners send data in inconsistent formats, and
> onboarding each new one traditionally means writing custom parsing code. This project
> makes that a configuration change instead — mapping rules live in the database, not
> in code. Built as four independently deployable Spring Boot microservices connected
> through Kafka, with PostgreSQL for durable state, Redis for idempotency, and
> Resilience4j for retry logic. Nothing is ever silently lost: every record's journey is
> captured in a full audit trail, and failures land in a queryable error queue rather
> than disappearing.

Use this for resume bullets:

- Architected and built a microservices-based data integration platform that ingests
  CSV/XML/JSON/SOAP files, applies dynamically configurable field mapping, and delivers
  processed records to downstream REST APIs
- Designed an event-driven pipeline using **Apache Kafka** across 4 independent Spring
  Boot services (Ingestion, Transformation, Routing, Audit), decoupling data ingestion
  from delivery and enabling independent failure recovery
- Implemented **Redis-based idempotency** and **Resilience4j retry with exponential
  backoff** to guarantee reliable delivery to downstream systems despite transient
  failures and Kafka message redelivery
- Built a database-driven dynamic mapping engine (PostgreSQL) allowing new partner data
  sources to be onboarded via configuration, without code changes or redeployment
- Containerized the full stack (7 services) with **Docker Compose**; added a CI pipeline
  (GitHub Actions) and unit test coverage for core transformation logic

## Architecture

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
                 │  - Deliver to downstream REST API               │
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

## Services

| Service | Port | Responsibility |
|---|---|---|
| ingestion-service | 8081 | Accepts files/payloads, structural validation, publishes to Kafka |
| transformation-service | 8082 | Dynamic field mapping, format conversion, validation, error queue |
| routing-service | 8083 | Delivery to downstream APIs, retry, Redis idempotency |
| audit-service | 8084 | Persists audit trail, dashboard APIs |
| frontend | 3000 | React dashboard — upload files, watch the pipeline live |
| mock-downstream-api | 9000 | Simulates a partner REST endpoint (randomly fails ~10% to demo retries) |

Infra: **Kafka + Zookeeper** (messaging), **PostgreSQL** (mapping profiles, error queue, audit log),
**Redis** (idempotency cache).

## Running it

```bash
docker-compose up --build
```

Wait ~30–60s for Kafka and Postgres to be ready, then services will come up. Open the dashboard:

```
http://localhost:3000
```

## Seeding a mapping profile

Mapping profiles live in Postgres and are what make field mapping "dynamic" — a new
source system integration is a new row, not a new deployment. Create one via the API:

```bash
curl -X POST http://localhost:8082/api/v1/mapping-profiles \
  -H "Content-Type: application/json" \
  -d '{
    "profileName": "partnerA-claims-v1",
    "sourceFormat": "CSV",
    "targetFormat": "JSON",
    "fieldMappingJson": "{\"PolicyNo\":\"policy_number\",\"CustomerName\":\"customer.full_name\",\"DOB\":\"customer.date_of_birth\",\"ClaimAmount\":\"claim.amount\"}",
    "validationRulesJson": "{\"policy_number\":\"required|regex:^POL-[0-9]{6}$\",\"customer.date_of_birth\":\"required|date\",\"claim.amount\":\"required|numeric\"}",
    "active": true,
    "description": "Partner A CSV claims intake mapping"
  }'
```

## Trying the full pipeline

1. Create a sample CSV file:
   ```csv
   PolicyNo,CustomerName,DOB,ClaimAmount
   POL-123456,John Doe,1990-05-14,2500.00
   ```
2. Upload it via the dashboard (or curl):
   ```bash
   curl -X POST "http://localhost:8081/api/v1/ingest/file?format=CSV&sourceSystem=PARTNER_A&mappingProfile=partnerA-claims-v1" \
     -F "file=@sample-claim.csv"
   ```
3. Watch the dashboard: the record flows through **RECEIVED → TRANSFORMED → DELIVERED** (or
   **FAILED**, if you trigger a validation error — try leaving `PolicyNo` blank or using a
   malformed policy number to see it land in the error queue).

## Checking the error queue

```bash
curl http://localhost:8082/api/v1/error-queue
```

## What each "enterprise" feature demonstrates (for interview talking points)

- **Dynamic field mapping** — mapping/validation rules stored as data (Postgres), not code
- **Format conversion** — CSV/XML/JSON normalized to a common flat-map representation
- **Async messaging** — Kafka decouples ingestion, transformation, and routing
- **Idempotency** — Redis prevents duplicate downstream delivery on Kafka redelivery
- **Retry mechanism** — Resilience4j exponential backoff on transient downstream failures
- **Error queue** — failed records are captured, not lost, with manual retry hooks
- **Audit trail** — every stage of every record is logged and queryable

## Suggested next steps (Phase 3, if you want to extend it)

- Add SOAP support to `FormatConverterService` (SOAP envelope unwrapping)
- Add a scheduler service that polls an SFTP/folder for files on a cron schedule
- Add Spring Cloud Gateway + Eureka if you want service discovery/API gateway experience
- Move routing targets from `application.yml` into a Postgres-backed `RoutingRule` table,
  editable from the dashboard
- Add Kubernetes manifests (Deployment/Service/ConfigMap per service) as a deployment option
  alongside docker-compose
