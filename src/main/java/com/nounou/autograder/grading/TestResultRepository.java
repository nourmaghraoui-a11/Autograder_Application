package com.nounou.autograder.grading;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TestResultRepository extends JpaRepository<TestResult, Long> {

    List<TestResult> findBySubmissionIdOrderByIdAsc(Long submissionId);
}
