package com.nounou.autograder.plagiarism;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PlagiarismMatchRepository extends JpaRepository<PlagiarismMatch, Long> {

    List<PlagiarismMatch> findByAssignmentIdOrderBySimilarityScoreDesc(Long assignmentId);

    void deleteByAssignmentId(Long assignmentId);
}
