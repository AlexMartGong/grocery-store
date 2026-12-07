-- =====================================================================
-- Migration 2026-12-05: v_sales_today counts the America/Mexico_City day
-- =====================================================================
-- The previous view filtered with `created_at::date = CURRENT_DATE`. Both sides use the session
-- TimeZone, which pgjdbc sets from the JVM default: UTC in the ventacore-app container. "Today" was
-- therefore the UTC day, rolling over at 18:00 Mexico City time (the sales-today card reset at 6 pm
-- and kept last night's after-6-pm sales in the morning). The ::date cast also defeated
-- idx_sales_completed. The new filter is a half-open created_at range over the local day.
--
-- View body only: same columns and types, so ddl-auto=validate is unaffected and this can be
-- applied before or after deploying any app version.
--
--   docker exec -i ventacore-db psql -U postgres -d grocerystore -v ON_ERROR_STOP=1 \
--     < src/main/resources/migrations/2026-12-05-sales-today-timezone.sql
--
-- Idempotent (CREATE OR REPLACE) and transactional: safe to re-run.
-- Mirrors v_sales_today in script.sql (DASHBOARD VIEWS).

BEGIN;

CREATE OR REPLACE VIEW v_sales_today AS
SELECT store_id,
       COUNT(*)             AS tickets,
       SUM(total_amount)    AS day_total,
       SUM(amount_paid)     AS day_collected,
       SUM(amount_credited) AS day_on_credit
FROM sales
WHERE created_at >= (date_trunc('day', now() AT TIME ZONE 'America/Mexico_City') AT TIME ZONE 'America/Mexico_City')
  AND created_at < ((date_trunc('day', now() AT TIME ZONE 'America/Mexico_City') + INTERVAL '1 day')
                    AT TIME ZONE 'America/Mexico_City')
  AND status = 'COMPLETED'
GROUP BY store_id;

COMMIT;
