-- A store may or may not be registered with FBR, so the NTN is optional.
-- The unique constraint is kept: PostgreSQL allows many NULLs under UNIQUE.
ALTER TABLE stores ALTER COLUMN ntn DROP NOT NULL;
