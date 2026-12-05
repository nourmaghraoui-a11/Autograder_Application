-- Step 3 & 4: submissions, test_results, and execution_logs tables

CREATE TABLE submissions (
    id BIGSERIAL PRIMARY KEY,
    assignment_id BIGINT NOT NULL REFERENCES assignments (id) ON DELETE CASCADE,
    student_id BIGINT NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    attempt_number INTEGER NOT NULL,
    status VARCHAR(20) NOT NULL,
    score DOUBLE PRECISION,
    max_score DOUBLE PRECISION,
    submitted_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    finished_at TIMESTAMP WITH TIME ZONE,
    archive_path VARCHAR(512) NOT NULL,
    override_reason TEXT,
    CONSTRAINT chk_submissions_attempt CHECK (attempt_number > 0),
    CONSTRAINT chk_submissions_status CHECK (status IN ('QUEUED', 'RUNNING', 'GRADED', 'ERROR', 'TIMEOUT'))
);

CREATE INDEX idx_submissions_assignment_student ON submissions (assignment_id, student_id);
CREATE INDEX idx_submissions_status ON submissions (status);

-- Enforces at the database level that a student cannot have two simultaneous active submissions
CREATE UNIQUE INDEX uq_submissions_active_per_student
    ON submissions (assignment_id, student_id)
    WHERE status IN ('QUEUED', 'RUNNING');

CREATE TABLE test_results (
    id BIGSERIAL PRIMARY KEY,
    submission_id BIGINT NOT NULL REFERENCES submissions (id) ON DELETE CASCADE,
    test_name VARCHAR(255) NOT NULL,
    passed BOOLEAN NOT NULL,
    points_earned DOUBLE PRECISION NOT NULL,
    message TEXT
);

CREATE INDEX idx_test_results_submission_id ON test_results (submission_id);

CREATE TABLE execution_logs (
    id BIGSERIAL PRIMARY KEY,
    submission_id BIGINT NOT NULL REFERENCES submissions (id) ON DELETE CASCADE,
    line_number INTEGER NOT NULL,
    content TEXT NOT NULL,
    timestamp TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_execution_logs_submission_line UNIQUE (submission_id, line_number)
);

CREATE INDEX idx_execution_logs_submission_id ON execution_logs (submission_id);
