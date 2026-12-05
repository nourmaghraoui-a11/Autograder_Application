package com.nounou.autograder.execution;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.core.DefaultDockerClientConfig;
import com.github.dockerjava.core.DockerClientImpl;
import com.github.dockerjava.httpclient5.ApacheDockerHttpClient;
import com.nounou.autograder.assignment.AssignmentConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Real Docker integration test verifying that infinite loops are strictly killed on timeout
 * and containers are always destroyed afterward.
 */
class DockerSandboxRunnerIntegrationTest {

    @TempDir
    Path tempDir;

    @Test
    void killsInfiniteLoopContainerOnStrictTimeoutAndCleansUp() throws Exception {
        DockerProperties props = new DockerProperties("unix:///var/run/docker.sock", "", "1000:1000", false);
        DefaultDockerClientConfig clientConfig = DefaultDockerClientConfig.createDefaultConfigBuilder()
                .withDockerHost(props.host())
                .build();
        ApacheDockerHttpClient httpClient = new ApacheDockerHttpClient.Builder()
                .dockerHost(clientConfig.getDockerHost())
                .sslConfig(clientConfig.getSSLConfig())
                .connectionTimeout(Duration.ofSeconds(10))
                .responseTimeout(Duration.ofSeconds(60))
                .build();
        DockerClient dockerClient = DockerClientImpl.getInstance(clientConfig, httpClient);

        int containersBefore = dockerClient.listContainersCmd().withShowAll(true).exec().size();

        DockerSandboxRunner runner = new DockerSandboxRunner(props, dockerClient);
        Path workspace = Files.createDirectories(tempDir.resolve("infinite-loop-ws"));

        AssignmentConfig infiniteLoopConfig = new AssignmentConfig(
                "java",
                "alpine:3.20",
                new AssignmentConfig.TestsConfig("sh -c \"while true; do sleep 1; done\"", "target/surefire-reports"),
                List.of(new AssignmentConfig.GradingRule("testLoop", 5.0)),
                new AssignmentConfig.LimitsConfig(5, 128, false)
        );

        List<String> logs = new CopyOnWriteArrayList<>();
        ExecutionResult result = runner.execute(new ExecutionRequest(99L, workspace, infiniteLoopConfig, logs::add));

        assertThat(result.status()).isEqualTo(ExecutionStatus.TIMEOUT);
        assertThat(result.timedOut()).isTrue();
        assertThat(result.duration()).isLessThan(Duration.ofSeconds(20));

        // Ensure no sandbox container was left behind
        int containersAfter = dockerClient.listContainersCmd().withShowAll(true).exec().size();
        assertThat(containersAfter).isEqualTo(containersBefore);
    }

    @Test
    void executesNormalCommandAndStreamsStdoutLines() throws Exception {
        DockerProperties props = new DockerProperties("unix:///var/run/docker.sock", "", "1000:1000", false);
        DockerSandboxRunner runner = new DockerSandboxRunner(props);
        Path workspace = Files.createDirectories(tempDir.resolve("hello-ws"));

        AssignmentConfig config = new AssignmentConfig(
                "java",
                "alpine:3.20",
                new AssignmentConfig.TestsConfig("sh -c \"echo line-one && echo line-two\"", "target/surefire-reports"),
                List.of(new AssignmentConfig.GradingRule("testHello", 2.0)),
                new AssignmentConfig.LimitsConfig(15, 128, false)
        );

        List<String> logs = new CopyOnWriteArrayList<>();
        ExecutionResult result = runner.execute(new ExecutionRequest(100L, workspace, config, logs::add));

        assertThat(result.status()).isEqualTo(ExecutionStatus.COMPLETED);
        assertThat(result.exitCode()).isZero();
        assertThat(logs).contains("line-one", "line-two");
    }
}
