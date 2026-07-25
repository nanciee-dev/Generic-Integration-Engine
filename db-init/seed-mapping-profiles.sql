-- Runs automatically on first Postgres container start (mounted to docker-entrypoint-initdb.d).
-- Note: transformation-service and audit-service create their own tables via
-- Hibernate ddl-auto=update on startup, so this script only needs to seed data.
-- If services haven't started yet when Postgres first initializes, run this
-- manually instead: docker exec -i <postgres_container> psql -U postgres -d integration_engine < db-init/seed-mapping-profiles.sql

-- Wait for transformation-service's first startup to create the table, then run:
--   INSERT INTO mapping_profile (...) VALUES (...)
-- For convenience, here's the seed data as a reference/manual script:

-- Example profile: CSV claims file from Partner A -> canonical JSON
-- fieldMappingJson maps source CSV headers to canonical dot-notation output fields.
-- validationRulesJson enforces required fields + a policy number pattern.

/*
INSERT INTO mapping_profile (profile_name, source_format, target_format, field_mapping_json, validation_rules_json, active, description)
VALUES (
  'partnerA-claims-v1',
  'CSV',
  'JSON',
  '{"PolicyNo":"policy_number","CustomerName":"customer.full_name","DOB":"customer.date_of_birth","ClaimAmount":"claim.amount"}',
  '{"policy_number":"required|regex:^POL-[0-9]{6}$","customer.date_of_birth":"required|date","claim.amount":"required|numeric"}',
  true,
  'Partner A CSV claims intake mapping'
) ON CONFLICT (profile_name) DO NOTHING;
*/
