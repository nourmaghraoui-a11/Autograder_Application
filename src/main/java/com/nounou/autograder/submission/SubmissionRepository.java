package com.nounou.autograder.submission;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SubmissionRepository extends JpaRepository<Submission, Long> {

    int countByAssignmentIdAndStudentId(Long assignmentId, Long studentId);

    boolean existsByAssignmentIdAndStudentIdAndStatusIn(
            Long assignmentId, Long studentId, Collection<SubmissionStatus> statuses);

    @Query("""
            SELECT s FROM Submission s
            JOIN FETCH s.assignment a
            JOIN FETCH a.course c
            JOIN FETCH c.teacher
            JOIN FETCH s.student
            WHERE s.id = :id
            """)
    Optional<Submission> findByIdWithDetails(Long id);

    @Query("""
            SELECT s FROM Submission s
            JOIN FETCH s.student
            WHERE s.assignment.id = :assignmentId
            ORDER BY s.student.id ASC, s.attemptNumber DESC
            """)
    List<Submission> findByAssignmentIdWithStudent(Long assignmentId);

    @Modifying
    @Query("UPDATE Submission s SET s.status = 'ERROR', s.finishedAt = :finishedAt WHERE s.status = 'RUNNING'")
    int markStuckRunningAsError(Instant finishedAt);
}
