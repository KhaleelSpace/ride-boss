-- Add a normalized key without changing existing mobileNumber values.
-- Existing duplicate numbers are deliberately left unclaimed (NULL) so no account is
-- deleted, rewritten, or blocked by this migration. New profile saves check legacy
-- values in the service and the unique index protects concurrent new claims.
ALTER TABLE "User" ADD COLUMN "normalizedMobileNumber" TEXT;

WITH cleaned AS (
  SELECT
    id,
    CASE
      WHEN length(regexp_replace("mobileNumber", '[^0-9]', '', 'g')) = 12
        AND left(regexp_replace("mobileNumber", '[^0-9]', '', 'g'), 2) = '91'
      THEN right(regexp_replace("mobileNumber", '[^0-9]', '', 'g'), 10)
      WHEN length(regexp_replace("mobileNumber", '[^0-9]', '', 'g')) = 10
      THEN regexp_replace("mobileNumber", '[^0-9]', '', 'g')
      ELSE NULL
    END AS normalized
  FROM "User"
  WHERE "mobileNumber" IS NOT NULL
),
unique_numbers AS (
  SELECT normalized
  FROM cleaned
  WHERE normalized ~ '^[6-9][0-9]{9}$'
  GROUP BY normalized
  HAVING count(*) = 1
)
UPDATE "User" AS u
SET "normalizedMobileNumber" = c.normalized
FROM cleaned AS c
JOIN unique_numbers AS n ON n.normalized = c.normalized
WHERE u.id = c.id;

CREATE UNIQUE INDEX "User_normalizedMobileNumber_key"
ON "User"("normalizedMobileNumber");
