-- Global units of measure: exactly FBR's Digital Invoicing UOM list, nothing else.
-- The backend applies the same file on every start (UnitsOfMeasureSeeder); this runs it for a
-- database the backend has not started against yet. Idempotent.

BEGIN;
\ir ../../src/main/resources/db/reference/units_of_measure.sql
COMMIT;
