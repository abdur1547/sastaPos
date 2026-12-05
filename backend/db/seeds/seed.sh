#!/usr/bin/env bash
# Seeds the dev Postgres database. Usage: ./seed.sh [reset]
# Env: PGHOST PGPORT PGUSER PGPASSWORD PGDATABASE (defaults match docker-compose.yml).
set -euo pipefail
cd "$(dirname "$0")"
export PGHOST="${PGHOST:-localhost}" PGPORT="${PGPORT:-5432}" PGUSER="${PGUSER:-postgres}" \
       PGPASSWORD="${PGPASSWORD:-postgres}" PGDATABASE="${PGDATABASE:-sastaPos}"

if [[ "${1:-}" == "reset" ]]; then
  echo "Resetting dev seed data..."
  psql -v ON_ERROR_STOP=1 -f 99_reset_seed_data.sql
fi

# Units of measure, tax categories, tax rules and the pos_info row are seeded by the Flyway
# migrations (V1, V8): start the backend once against an empty database before running this.

echo "1/4 Filling dev POS identity..."
psql -v ON_ERROR_STOP=1 -f 03_pos_info.sql

echo "2/4 Seeding store, business settings, users, and store FBR settings..."
psql -v ON_ERROR_STOP=1 -f 00_store.sql

echo "3/4 Seeding representative wholesale customers & vendors..."
psql -v ON_ERROR_STOP=1 -f 05_dev_parties.sql

echo "4/4 Seeding product catalogue and initial inventory movements..."
psql -v ON_ERROR_STOP=1 -f 02_products.sql

echo "Seed completed successfully!"
