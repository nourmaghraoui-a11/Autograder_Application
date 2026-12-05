package com.nounou.autograder.grading;

import com.nounou.autograder.assignment.Assignment;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

/**
 * Computes late submission eligibility and penalty fractions based on assignment deadlines.
 */
@Component
public class LatePenaltyCalculator {

    private static final long SECONDS_PER_DAY = 86_400L;

    public boolean isSubmissionRejected(Assignment assignment, Instant submittedAt) {
        Instant deadline = assignment.getDeadline();
        if (deadline == null || !submittedAt.isAfter(deadline)) {
            return false;
        }
        if (assignment.getLatePenaltyPerDay() <= 0.0) {
            return true;
        }
        return calculatePenaltyFraction(assignment, submittedAt) >= 1.0;
    }

    public double calculatePenaltyFraction(Assignment assignment, Instant submittedAt) {
        Instant deadline = assignment.getDeadline();
        if (deadline == null || !submittedAt.isAfter(deadline)) {
            return 0.0;
        }
        if (assignment.getLatePenaltyPerDay() <= 0.0) {
            return 1.0;
        }
        long secondsLate = Duration.between(deadline, submittedAt).getSeconds();
        long startedDaysLate = (secondsLate + SECONDS_PER_DAY - 1) / SECONDS_PER_DAY;
        return Math.min(1.0, startedDaysLate * assignment.getLatePenaltyPerDay());
    }
}
