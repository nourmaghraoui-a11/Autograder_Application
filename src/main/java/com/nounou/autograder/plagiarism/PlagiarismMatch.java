package com.nounou.autograder.plagiarism;

import com.nounou.autograder.assignment.Assignment;
import com.nounou.autograder.submission.Submission;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * Pairwise plagiarism similarity result between two submissions of the same assignment.
 */
@Entity
@Table(
        name = "plagiarism_matches",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_plagiarism_pair",
                columnNames = {"assignment_id", "submission_a_id", "submission_b_id"})
)
@Getter
@Setter
@NoArgsConstructor
public class PlagiarismMatch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "assignment_id", nullable = false)
    private Assignment assignment;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "submission_a_id", nullable = false)
    private Submission submissionA;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "submission_b_id", nullable = false)
    private Submission submissionB;

    @Column(name = "similarity_score", nullable = false)
    private double similarityScore;

    @Column(name = "computed_at", nullable = false)
    private Instant computedAt;

    @PrePersist
    void onCreate() {
        if (this.computedAt == null) {
            this.computedAt = Instant.now();
        }
    }
}
