# Interview Prep — Generic Integration Engine

How to use this: don't memorize the answers word for word. Understand *why* each answer
is true, so you can handle follow-ups and rephrasing.

---

## Section A — "Tell me about this project" (opening pitch)

**Q: Walk me through this project.**

> "It's a generic integration engine — a system that ingests data from partners in
> different formats like CSV, XML, and JSON, transforms it into a standard internal
> format using configurable mapping rules, validates it, and delivers it to downstream
> systems reliably. I built it as four Spring Boot microservices connected through
> Kafka: Ingestion, Transformation, Routing, and Audit, all containerized with Docker.
> The core idea — and what makes it different from a typical CRUD project — is that
> onboarding a new data source is a configuration change in the database, not a code
> change. I based it on real integration challenges I've worked on with SOAP/XML and
> insurance data."

**Q: Why did you build this instead of a typical CRUD app?**

> "Most portfolio projects are to-do apps or e-commerce clones, which don't demonstrate
> the kind of problems I actually solve at work — async processing, data transformation,
> handling partial failures gracefully. I wanted something that shows architectural
> thinking: how do you decouple services, how do you not lose data when something
> downstream fails, how do you make a system configurable instead of hardcoded."

---

## Section B — Architecture & Microservices

**Q: Why microservices instead of a monolith here?**

> "Each stage of this pipeline has a different scaling and failure profile. Ingestion
> is I/O bound and needs to respond fast. Transformation is CPU/logic-heavy. Routing
> depends on external systems that can be slow or flaky. Splitting them means I can
> scale Routing Service independently if a downstream partner API is slow, without
> touching Ingestion. It also means a bug in the mapping engine can't crash the service
> that's actively accepting new files."

**Q: What's the downside of microservices here — would you defend that trade-off?**

> "Honestly, for a system this size, a monolith would've been faster to build and debug
> — distributed systems add real complexity: network calls can fail in ways in-process
> calls can't, and tracing a request across four services is harder than one stack
> trace. I chose microservices deliberately to practice and demonstrate that
> architecture, but I'd tell a team: don't reach for microservices by default, reach
> for them when you have an actual scaling or team-ownership reason to."

**Q: How do the services communicate?**

> "Asynchronously through Kafka, not direct REST calls to each other. Ingestion
> publishes to a raw-payloads topic, Transformation consumes it and publishes to a
> transformed-records topic, Routing consumes that and publishes audit events to a
> final topic that Audit Service consumes. No service calls another service's REST API
> directly — that's the point. It decouples them."

**Q: What if you needed synchronous request/response between two of these services?**

> "Then I'd use REST or Feign directly for that specific interaction — Kafka isn't the
> right tool for 'give me an answer right now.' It's right here because ingestion
> doesn't need to know if transformation succeeded immediately; it just needs to hand
> off the work reliably."

---

## Section C — Kafka & Messaging

**Q: Why Kafka specifically, not RabbitMQ or another queue?**

> "Kafka gives me replay — if I need to reprocess all of last week's records through a
> fixed mapping profile, I can reset the consumer offset and replay the topic. A
> traditional queue like RabbitMQ deletes a message once it's consumed. Kafka also
> handles high throughput well, which matters if this were ingesting large batch files.
> For a project this size RabbitMQ would honestly work fine too — Kafka was partly a
> deliberate choice to demonstrate familiarity with it since it's common in enterprise
> integration stacks."

**Q: What happens if a Kafka consumer crashes mid-processing?**

> "Because I use manual acknowledgment (`ENABLE_AUTO_COMMIT_CONFIG=false`), the offset
> only commits after processing finishes — either successfully published downstream, or
> written to the error queue. If the service crashes before that, Kafka redelivers the
> message to another consumer in the group when it rebalances. That's also why Routing
> Service has the Redis idempotency check — redelivery could otherwise cause duplicate
> downstream calls."

**Q: Why do you acknowledge the Kafka message even when transformation fails?**

> "Because the failure is durably captured in the error queue table first. If I didn't
> acknowledge it, Kafka would keep redelivering that same broken record forever and
> block every record behind it in that partition. The error queue is the actual safety
> net — not Kafka retry."

**Q: How would you handle ordering guarantees if a customer's records need to be
processed in order?**

> "Kafka guarantees order within a partition, not across partitions. I'd need to key
> messages by something like customer ID or policy number so all of one customer's
> records land on the same partition — right now I'm keying by recordId, which spreads
> them randomly. That's a real gap I'd fix if ordering mattered for the use case."

---

## Section D — Data Transformation & Mapping

**Q: How does the dynamic field mapping actually work?**

> "Every input format — CSV, XML, JSON — gets converted to a common flat map using dot
> notation for nested fields, like `customer.name`. Then a MappingProfile record,
> stored in Postgres, has a JSON dictionary mapping source field names to target field
> names. The Transformation Service just looks up source keys in that dictionary and
> renames them. Because the mapping lives in the database, adding a new partner is a
> database insert, not a code deployment."

**Q: What if two partners send the same logical field with wildly different
structures — like one sends a flat 'address' string and another sends nested
street/city/zip?**

> "Right now my mapping is a straight rename — it can't do structural transformation,
> only field renaming. For that case I'd need a more expressive rule (or a small script
> per profile) that can combine or split fields, not just map one key to another. That's
> a real limitation of the current design — I kept it simple on purpose, but a
> production version would need a transformation expression language, not just a
> lookup dictionary."

**Q: How do you handle a CSV file with hundreds of rows — doesn't your pipeline process
one record at a time?**

> "Each row becomes its own independent record. When a CSV is uploaded, Ingestion
> Service parses it with a real CSV parser, splits it into individual header+single-row
> CSV strings, and publishes each as its own message to Kafka with its own recordId.
> So a 500-row file becomes 500 independent messages that flow through Transformation
> and Routing in parallel, each with its own audit trail — if row 200 fails validation,
> rows 1-199 and 201-500 aren't affected. I did this specifically because per-file
> processing would mean one bad row corrupts or blocks the whole file."

**Q: Why validate after mapping, not before?**

> "Validation rules are written against canonical field names (like `policy_number`),
> not each partner's raw field names (`PolicyNo` vs `pol_num` vs whatever). Validating
> after mapping means I write one set of validation rules per canonical schema instead
> of duplicating validation logic per source format."

---

## Section E — Reliability, Retry, Idempotency

**Q: Explain the retry mechanism.**

> "Routing Service uses Resilience4j's `@Retry` annotation on the delivery call. If the
> downstream API returns a 5xx or times out, it retries up to 4 times with exponential
> backoff — 2 seconds, 4, 8, and so on. That handles transient failures, like the
> downstream service being briefly overloaded, without me writing retry loops by hand."

**Q: What happens after retries are exhausted?**

> "Currently it logs a FAILED audit event. Something I'd add with more time: push it
> back to the same error queue the Transformation Service uses, so it's not just a log
> line — it's a record someone can actually go retry or investigate."

**Q: What's idempotency, and why do you need it here?**

> "Idempotency means doing the same operation twice has the same effect as doing it
> once. I need it because Kafka can redeliver a message — if my service processed a
> record, sent it downstream, but crashed before committing the offset, Kafka will hand
> that same message to another consumer. Without protection, that means the downstream
> partner gets the same claim submitted twice. I use Redis: before delivering, I check
> if `delivered:<recordId>` exists. If it does, I skip. If the delivery succeeds, I set
> that key with a 24-hour expiry."

**Q: Why 24 hours for the idempotency TTL — how did you pick that?**

> "Honestly, a reasonable guess for this project — long enough to cover realistic Kafka
> redelivery windows, short enough not to bloat Redis. In a real system, I'd base it on
> the partner's SLA for how long a resend attempt might reasonably happen."

---

## Section F — Databases & Storage

**Q: Why Postgres for mapping profiles and audit logs, and Redis for idempotency —
why not one database for everything?**

> "Different access patterns. Mapping profiles and audit logs are relational,
> infrequently written, need durability, and benefit from structured queries — Postgres
> fits that. The idempotency check is a single key lookup that happens on every single
> delivery and needs to be fast, with automatic expiry — that's exactly what Redis is
> built for. Using Postgres for that would work but add unnecessary latency and I'd
> have to build my own TTL cleanup."

**Q: Your schema uses `ddl-auto: update` — is that OK for production?**

> "No, and I'd call that out myself in an interview. It's fine for a demo because
> Hibernate auto-creates tables on startup, but in production I'd use Flyway or
> Liquibase for versioned, reviewable schema migrations. `ddl-auto: update` can make
> unexpected or unsafe changes to a live schema."

---

## Section G — Docker & Deployment

**Q: Walk me through what happens when I run `docker-compose up`.**

> "It builds and starts seven containers: Zookeeper and Kafka for messaging, Postgres,
> Redis, the four Spring Boot services, a mock downstream API that simulates a partner
> endpoint, and the React frontend served through Nginx. Docker Compose handles the
> startup dependencies — for example, Transformation Service waits for Kafka and
> Postgres to be declared as dependencies before it starts, though for full readiness
> I'd add healthchecks rather than relying on just `depends_on`, which only waits for
> container start, not the app inside being ready."

**Q: Would you use Kubernetes instead?**

> "For a project this size, docker-compose is the right tool — it's simpler and does
> everything I need locally. I'd reach for Kubernetes if I needed things
> docker-compose doesn't give me: auto-scaling replicas, rolling deployments, or
> multi-node orchestration in a real production cluster. I left it as a documented next
> step rather than building it, since building it without a real need would be
'resume-driven development' rather than solving an actual problem."

---

## Section H — Testing & Code Quality

**Q: What did you test, and why those parts specifically?**

> "I focused unit tests on the Transformation Service's core logic — format conversion,
> field mapping, and validation rules — because that's where the actual business logic
> and bugs would live. Controllers and Kafka listeners are mostly plumbing; the value is
> in testing the transformation logic in isolation, without needing Kafka or Postgres
> running. I'd add integration tests with Testcontainers next, to verify the full
> Kafka → Postgres flow end to end."

**Q: How would you test the Kafka consumer logic itself?**

> "With embedded Kafka (Spring Kafka Test) or Testcontainers running a real Kafka
> broker in a test container — publish a message, assert the consumer processed it
> correctly and either published downstream or wrote to the error queue. I didn't build
> that yet; it's the natural next step after unit tests."

---

## Section I — Honest / Gotcha Questions (be ready, don't get defensive)

**Q: This looks like a lot of code for the timeframe you built it in — did you use AI
tools?**

> "Yes, I used AI-assisted tools to scaffold the boilerplate faster — Spring Boot config,
> Docker files, repetitive CRUD controllers. But the architecture decisions — why Kafka,
> why the mapping profile is a database table not code, how idempotency and retry work
> together, what the known limitations are — those are mine, and I can defend every one
> of them, which is what I'd expect to actually be asked about." *(Be honest if asked
   directly — reviewers respect this far more than pretending otherwise, and you clearly
   understand the design well enough to explain it.)*

**Q: What's the biggest weakness in this design?**

> "No authentication on any service — that's the one I'd fix first before this ever
> touched real data. After that, I'd say the lack of a proper database migration tool;
> I'm using Hibernate's auto-update, which isn't safe for a real production schema."

**Q: If this had to handle 10x the volume, what would break first?**

> "Kafka partition count and consumer parallelism — right now each service likely runs
> a single consumer instance. I'd scale by increasing partitions and running multiple
> instances of each service, which Kafka's consumer group model supports natively.
> I'd also want to load-test the CSV batch splitting — it currently publishes every row
> as an individual Kafka message synchronously within the request, so a very large file
> (say, 50,000 rows) uploaded in one request would be slow to acknowledge back to the
> caller. I'd move that to an async job with a status-polling endpoint for large files."

---

## Section J — Behavioral (connect it back to your real experience)

**Q: How does this relate to your actual work experience?**

> "Directly — I've worked with SOAP/XML and insurance integrations, where every partner
> file was a bespoke, mostly-hardcoded parsing job. This project is me generalizing
> that pain point into something reusable: instead of writing new code for every
> partner, you write a new mapping profile. It's the tool I wish existed in some of
> that past work."

**Q: What was the hardest part to build?**

> "Getting the format conversion to a common representation right — CSV, XML, and JSON
> all have fundamentally different shapes (XML and JSON can nest, CSV can't), so
   flattening all three into the same dot-notation map so the mapping engine could treat
   them identically took the most iteration."
