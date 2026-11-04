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

echo "1/7 Seeding statutory tax categories..."
psql -v ON_ERROR_STOP=1 -f 01_tax_categories.sql

echo "2/7 Seeding statutory FBR units of measure & wholesale packaging..."
psql -v ON_ERROR_STOP=1 -f 02_units_of_measure.sql

echo "3/7 Seeding POS info singleton..."
psql -v ON_ERROR_STOP=1 -f 03_pos_info.sql

echo "4/7 Seeding statutory tax rules catalogue..."
psql -v ON_ERROR_STOP=1 -f 04_tax_rules.sql

echo "5/7 Seeding store, business settings, users, and store FBR settings..."
psql -v ON_ERROR_STOP=1 -f 00_store.sql

echo "6/7 Seeding representative wholesale customers & vendors..."
psql -v ON_ERROR_STOP=1 -f 05_dev_parties.sql

echo "7/7 Seeding product catalogue and initial inventory movements..."
psql -v ON_ERROR_STOP=1 -f 02_products.sql

echo "Seed completed successfully!"
