-- Step 7: plagiarism_matches table

CREATE TABLE plagiarism_matches (
    id BIGSERIAL PRIMARY KEY,
    assignment_id BIGINT NOT NULL REFERENCES assignments (id) ON DELETE CASCADE,
    submission_a_id BIGINT NOT NULL REFERENCES submissions (id) ON DELETE CASCADE,
    submission_b_id BIGINT NOT NULL REFERENCES submissions (id) ON DELETE CASCADE,
    similarity_score DOUBLE PRECISION NOT NULL,
    computed_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_plagiarism_distinct_pair CHECK (submission_a_id < submission_b_id),
    CONSTRAINT chk_plagiarism_score_range CHECK (similarity_score >= 0.0 AND similarity_score <= 1.0),
    CONSTRAINT uq_plagiarism_pair UNIQUE (assignment_id, submission_a_id, submission_b_id)
);

CREATE INDEX idx_plagiarism_assignment_id ON plagiarism_matches (assignment_id);
