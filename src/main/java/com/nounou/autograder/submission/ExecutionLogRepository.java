package com.nounou.autograder.submission;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ExecutionLogRepository extends JpaRepository<ExecutionLog, Long> {

    List<ExecutionLog> findBySubmissionIdAndLineNumberGreaterThanOrderByLineNumberAsc(
            Long submissionId, int lastLineNumber);
}
