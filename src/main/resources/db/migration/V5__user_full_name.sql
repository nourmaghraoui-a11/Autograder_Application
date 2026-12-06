-- Step 5: add optional human-readable full_name to users

ALTER TABLE users
    ADD COLUMN full_name VARCHAR(120);
