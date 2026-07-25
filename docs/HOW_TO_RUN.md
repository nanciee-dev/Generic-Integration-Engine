# How to Run This Project — Complete Guide

This walks you through running everything from zero, step by step. Follow it in order.

---

## 1. Prerequisites — install these first

You need **Docker Desktop** installed and running. That's it — you do NOT need Java,
Maven, or Node installed on your machine, because everything builds inside Docker
containers.

- **Windows/Mac**: Download Docker Desktop from https://www.docker.com/products/docker-desktop
- **Linux**: Install `docker` and `docker-compose` via your package manager

Check it's installed and running:
```bash
docker --version
docker compose version
```
If both print a version number, you're good. If Docker Desktop isn't running, start it
now — you'll see its icon in your system tray/menu bar when it's active.

**Free disk space needed**: roughly 3-4 GB (for Kafka, Postgres, and all the built images).

---

## 2. Unzip the project

Unzip `generic-integration-engine.zip` anywhere on your machine, then open a terminal
inside the `integration-engine` folder:

```bash
cd path/to/integration-engine
```

Confirm you're in the right place:
```bash
ls
```
You should see: `ingestion-service`, `transformation-service`, `routing-service`,
`audit-service`, `frontend`, `docker-compose.yml`, `README.md`, `docs`, `samples`, etc.

---

## 3. Build and start everything

One command starts all 7 containers (Kafka, Zookeeper, Postgres, Redis, the 4
microservices, the mock downstream API, and the frontend):

```bash
docker compose up --build
```

**What happens now**: Docker will download base images (first time only, takes a few
minutes), then build each service (compiling the Java code, building the React app),
then start everything. You'll see a lot of log output — that's normal.

**This first run takes 5-10 minutes.** Every run after this is much faster because
Docker caches the build layers.

**Wait for these signs it's ready**:
- You'll see Kafka log lines mentioning "started" 
- You'll see each Spring Boot service print something like:
  ```
  Started IngestionServiceApplication in X seconds
  Started TransformationServiceApplication in X seconds
  Started RoutingServiceApplication in X seconds
  Started AuditServiceApplication in X seconds
  ```
- The frontend container will just start silently (nginx doesn't log much)

If you want to run it in the background instead of watching logs fill your terminal:
```bash
docker compose up --build -d
```
Then check status anytime with:
```bash
docker compose ps
```
All services should say "Up" or "running".

---

## 4. Open the dashboard

Once everything is up, open your browser to:

```
http://localhost:3000
```

You should see the "Generic Integration Engine — Dashboard" page with summary cards
(all showing 0) and an empty audit log table. That confirms the frontend can already
reach the Audit Service.

If you see an error banner saying it can't reach audit-service, wait 10-20 more
seconds — Postgres/Kafka sometimes take a moment longer to be fully ready even after
the containers say "Up".

---

## 5. Create a mapping profile (required before uploading anything)

The system doesn't know how to process a file until you tell it what a "partnerA-claims-v1"
mapping profile looks like. Run this once:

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

**On Windows, if `curl` doesn't work in PowerShell**, either:
- Use Git Bash / WSL instead, or
- Import `postman/integration-engine.postman_collection.json` into Postman and click
  "1. Create Mapping Profile" (easier — see step 7 below)

You should get back a JSON response echoing the profile you just created. That means
it worked.

**Verify it saved correctly**:
```bash
curl http://localhost:8082/api/v1/mapping-profiles
```
You should see your profile in a JSON array.

---

## 6. Upload a test file and watch it flow through

Sample files are already in the `samples/` folder. Upload the batch CSV (4 rows):

```bash
curl -X POST "http://localhost:8081/api/v1/ingest/file?format=CSV&sourceSystem=PARTNER_A&mappingProfile=partnerA-claims-v1" \
  -F "file=@samples/sample-claims-batch.csv"
```

You should get a response like:
```json
{"totalRows":4,"accepted":4,"rejected":0,"records":[...]}
```

**Now go back to the dashboard** (`http://localhost:3000`) — within a few seconds
(it polls every 4 seconds) you should see:
- Summary cards update: DELIVERED count goes up (or FAILED, if the mock downstream
  API randomly simulated a failure — it does that ~10% of the time on purpose, to
  show the retry mechanism)
- The audit log table fills with rows showing each record's journey

**Try the invalid file too**, to see the error queue in action:
```bash
curl -X POST "http://localhost:8081/api/v1/ingest/file?format=CSV&sourceSystem=PARTNER_A&mappingProfile=partnerA-claims-v1" \
  -F "file=@samples/sample-claim-invalid.csv"
```
This one has a badly-formatted policy number, so it should fail validation. Check the
error queue:
```bash
curl http://localhost:8082/api/v1/error-queue
```
You'll see it listed with the reason it failed.

**Or just upload files directly from the dashboard** — there's a form on the left side
of the page that does the same thing without needing curl at all. Click "Choose File",
pick a file from `samples/`, fill in the format/source/profile fields (they're
pre-filled with sensible defaults), and click "Upload & Ingest".

---

## 7. Using Postman instead of curl (recommended if you're not comfortable with terminal commands)

1. Install Postman: https://www.postman.com/downloads/
2. Open Postman → File → Import → select `postman/integration-engine.postman_collection.json`
3. You'll see 10 pre-built requests. Run them in order:
   - "1. Create Mapping Profile" first
   - "3. Ingest File" — you'll need to attach a file from `samples/` manually in the
     Body tab (Postman collections don't auto-include file uploads)
   - "8. Audit Summary" and "9. All Audit Logs" to see results

---

## 8. Stopping everything

When you're done:
```bash
docker compose down
```

This stops and removes the containers but **keeps your data** (Postgres data survives
via a Docker volume). Next time you run `docker compose up`, your mapping profiles will
still be there.

If you want a completely clean slate (wipe the database too):
```bash
docker compose down -v
```
(`-v` removes the volumes, including Postgres data — you'd need to recreate your
mapping profile after this.)

---

## 9. Running tests (without Docker)

If you have Java 17 and Maven installed locally, you can run the unit tests directly:

```bash
cd transformation-service
mvn test
```
```bash
cd ingestion-service
mvn test
```

You should see output like `Tests run: 6, Failures: 0, Errors: 0` for each.

---

## 10. Troubleshooting

**"Port already in use" error on startup**
Something else on your machine is using one of these ports: 3000, 5432, 6379, 8081-8084,
9000, 9092, 2181. Either stop that other program, or edit `docker-compose.yml` and
change the left side of the port mapping (e.g. `"3001:80"` instead of `"3000:80"`).

**Dashboard shows "Could not reach audit-service"**
Run `docker compose ps` — check `audit-service` says "Up". If it's restarting/crashing,
check its logs:
```bash
docker compose logs audit-service
```
Usually this means Postgres wasn't ready yet when it first started — give it another
minute and it should self-recover, or restart it: `docker compose restart audit-service`

**Upload returns "No mapping profile found"**
You skipped step 5 — go create the mapping profile first.

**A record shows FAILED in the dashboard**
Two possible reasons:
1. It failed validation (bad policy number format, missing required field) — check
   `curl http://localhost:8082/api/v1/error-queue`
2. The mock downstream API randomly simulated a failure (it does this ~10% of the
   time on purpose, in `mock-downstream-api/server.js`) — this is expected behavior,
   demonstrating the retry mechanism. Resilience4j retries it automatically up to 4
   times before giving up.

**Everything seems stuck / nothing happens after upload**
Check Kafka is actually running and the services connected to it:
```bash
docker compose logs kafka
docker compose logs transformation-service
```
Look for connection errors. Usually restarting the whole stack fixes it:
```bash
docker compose down && docker compose up --build
```

**Want to see a specific service's logs live**
```bash
docker compose logs -f transformation-service
```
(`-f` follows the log in real time; Ctrl+C to stop watching, doesn't stop the service)

---

## Quick reference — all URLs

| What | URL |
|---|---|
| Dashboard | http://localhost:3000 |
| Ingestion Service API | http://localhost:8081/api/v1/ingest |
| Transformation Service API | http://localhost:8082/api/v1/mapping-profiles |
| Error Queue | http://localhost:8082/api/v1/error-queue |
| Routing Service API | http://localhost:8083/api/v1/routing/targets |
| Audit Service API | http://localhost:8084/api/v1/audit/summary |
| Mock downstream API | http://localhost:9000 |
