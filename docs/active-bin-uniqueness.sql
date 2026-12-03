-- Run against the application's selected MySQL database with a DBA account.
-- Review duplicate groups before applying the ALTER. Resolve any duplicates
-- through the business process. The ALTER fails if active duplicates remain.
SELECT waybill_number, bin_number, COUNT(*) AS active_rows
FROM bins_transactions
WHERE deleted = FALSE
  AND waybill_number IS NOT NULL
  AND bin_number IS NOT NULL
GROUP BY waybill_number, bin_number
HAVING COUNT(*) > 1;

-- NULL keys permit retained soft-deleted rows without blocking a replacement.
ALTER TABLE bins_transactions
    ADD COLUMN active_bin_key TINYINT
        GENERATED ALWAYS AS (CASE WHEN deleted = FALSE THEN 1 ELSE NULL END) VIRTUAL,
    ADD CONSTRAINT uq_active_waybill_bin UNIQUE (waybill_number, bin_number, active_bin_key);
