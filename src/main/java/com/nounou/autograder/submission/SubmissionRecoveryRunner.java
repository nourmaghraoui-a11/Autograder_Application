package com.nounou.autograder.submission;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Recovers submissions left in {@link SubmissionStatus#RUNNING} across unexpected restarts
 * by transitioning them to {@link SubmissionStatus#ERROR}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SubmissionRecoveryRunner implements ApplicationRunner {

    private final SubmissionRepository submissionRepository;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        int recovered = submissionRepository.markStuckRunningAsError(Instant.now());
        if (recovered > 0) {
            log.warn("Recovered {} submission(s) stuck in RUNNING state to ERROR on startup.", recovered);
        }
    }
}
