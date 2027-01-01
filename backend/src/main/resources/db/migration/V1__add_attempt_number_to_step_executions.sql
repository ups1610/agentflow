-- Preserve existing step execution history while upgrading the retry-attempt schema.
-- IF EXISTS keeps fresh databases compatible: Hibernate creates the table with the
-- current entity mapping after Flyway has run.
ALTER TABLE IF EXISTS step_executions
    ADD COLUMN IF NOT EXISTS attempt_number INTEGER NOT NULL DEFAULT 1;
