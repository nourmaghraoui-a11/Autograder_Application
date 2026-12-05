-- Step 2: assignments table

CREATE TABLE assignments (
    id BIGSERIAL PRIMARY KEY,
    course_id BIGINT NOT NULL REFERENCES courses (id) ON DELETE CASCADE,
    title VARCHAR(255) NOT NULL,
    description TEXT,
    config_yaml TEXT NOT NULL,
    tests_archive_path VARCHAR(512) NOT NULL,
    deadline TIMESTAMP WITH TIME ZONE,
    max_submissions INTEGER NOT NULL DEFAULT 10,
    late_penalty_per_day DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_assignments_max_submissions CHECK (max_submissions > 0),
    CONSTRAINT chk_assignments_late_penalty CHECK (late_penalty_per_day >= 0.0 AND late_penalty_per_day <= 1.0)
);

CREATE INDEX idx_assignments_course_id ON assignments (course_id);
