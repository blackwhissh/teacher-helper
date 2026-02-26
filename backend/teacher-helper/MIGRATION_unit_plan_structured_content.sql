-- Optional migrations for unit_plans table
-- Hibernate ddl-auto: update adds new columns automatically

-- Add duration column (if not added by Hibernate):
-- ALTER TABLE unit_plans ADD COLUMN IF NOT EXISTS duration VARCHAR(50);

-- Run the following only if you want to remove deprecated columns:

-- ALTER TABLE unit_plans DROP COLUMN IF EXISTS overview;
-- ALTER TABLE unit_plans DROP COLUMN IF EXISTS objectives;
-- ALTER TABLE unit_plans DROP COLUMN IF EXISTS activities;
-- ALTER TABLE unit_plans DROP COLUMN IF EXISTS assessments;
-- ALTER TABLE unit_plans DROP COLUMN IF EXISTS resources;
