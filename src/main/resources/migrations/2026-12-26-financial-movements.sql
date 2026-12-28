-- =====================================================================
-- Migration 2026-12-26: financial_movements (finances module)
-- =====================================================================
-- script.sql is an initdb script (runs only on an empty volume), so databases
-- provisioned before this change need this applied by hand BEFORE deploying the
-- app version that maps FinancialMovement (ddl-auto=validate fails boot otherwise):
--
--   docker exec -i ventacore-db psql -U postgres -d grocerystore -v ON_ERROR_STOP=1 \
--     < 2026-12-26-financial-movements.sql
--
-- Idempotent (IF NOT EXISTS everywhere) and transactional: safe to re-run.
-- Mirrors MODULE 6 of script.sql.

BEGIN;

CREATE TABLE IF NOT EXISTS financial_movements
(
    id                 UUID PRIMARY KEY        DEFAULT gen_random_uuid(),
    store_id           UUID           NOT NULL REFERENCES stores (id) ON DELETE RESTRICT,
    user_id            UUID           NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    shift_id           UUID                    REFERENCES cash_register_shifts (id) ON DELETE SET NULL,
    type               VARCHAR(20)    NOT NULL
        CHECK (type IN ('RESTOCK', 'EXPENSE', 'CAPITAL_INJECTION')),
    concept            VARCHAR(120)   NOT NULL,
    amount             NUMERIC(10, 2) NOT NULL CHECK (amount > 0),
    movement_date      DATE           NOT NULL,
    affects_cash_shift BOOLEAN        NOT NULL DEFAULT TRUE,
    notes              TEXT,
    active             BOOLEAN        NOT NULL DEFAULT TRUE,
    created_at         TIMESTAMPTZ    NOT NULL DEFAULT NOW()
);

-- Store-scoped period listings and summaries.
CREATE INDEX IF NOT EXISTS idx_fin_movements_store_date ON financial_movements (store_id, movement_date DESC, created_at DESC);
-- Shift-close sums.
CREATE INDEX IF NOT EXISTS idx_fin_movements_shift ON financial_movements (shift_id) WHERE shift_id IS NOT NULL AND active = TRUE;
-- Concept grouping and autocomplete.
CREATE INDEX IF NOT EXISTS idx_fin_movements_concept ON financial_movements (store_id, LOWER(concept)) WHERE active = TRUE;

COMMIT;
