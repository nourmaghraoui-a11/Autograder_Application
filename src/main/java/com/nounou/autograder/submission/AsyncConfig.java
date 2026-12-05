package com.nounou.autograder.submission;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * Bounded async execution pool configuration limiting concurrent sandbox runs.
 */
@Configuration
@EnableAsync
@EnableConfigurationProperties(AsyncConfig.ExecutionProperties.class)
public class AsyncConfig {

    @ConfigurationProperties(prefix = "autograder.execution")
    public record ExecutionProperties(int maxConcurrent, int queueCapacity) {
        public ExecutionProperties {
            if (maxConcurrent <= 0) {
                maxConcurrent = 2;
            }
            if (queueCapacity <= 0) {
                queueCapacity = 50;
            }
        }
    }

    @Bean(name = "gradingExecutor")
    public ThreadPoolTaskExecutor gradingExecutor(ExecutionProperties properties) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(properties.maxConcurrent());
        executor.setMaxPoolSize(properties.maxConcurrent());
        executor.setQueueCapacity(properties.queueCapacity());
        executor.setThreadNamePrefix("autograder-exec-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        executor.initialize();
        return executor;
    }
}
