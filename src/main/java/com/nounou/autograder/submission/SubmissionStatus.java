package com.nounou.autograder.submission;

/**
 * Lifecycle status of a student code submission.
 */
public enum SubmissionStatus {
    QUEUED,
    RUNNING,
    GRADED,
    ERROR,
    TIMEOUT;

    public boolean isTerminal() {
        return this == GRADED || this == ERROR || this == TIMEOUT;
    }
}
