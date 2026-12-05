package com.nounou.autograder.execution;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.async.ResultCallback;
import com.github.dockerjava.api.command.CreateContainerResponse;
import com.github.dockerjava.api.command.WaitContainerResultCallback;
import com.github.dockerjava.api.exception.NotFoundException;
import com.github.dockerjava.api.model.AccessMode;
import com.github.dockerjava.api.model.Bind;
import com.github.dockerjava.api.model.Capability;
import com.github.dockerjava.api.model.Frame;
import com.github.dockerjava.api.model.HostConfig;
import com.github.dockerjava.api.model.Volume;
import com.github.dockerjava.core.DefaultDockerClientConfig;
import com.github.dockerjava.core.DockerClientImpl;
import com.github.dockerjava.httpclient5.ApacheDockerHttpClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Hardened Docker container {@link SandboxRunner} enforcing memory+swap equality,
 * 1 CPU, PID limits, disabled network by default, dropped Linux capabilities,
 * no-new-privileges, non-root user, tmpfs /tmp, read-only .m2 cache, strict timeout,
 * and guaranteed container cleanup.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "autograder.sandbox.mode", havingValue = "docker")
@EnableConfigurationProperties(DockerProperties.class)
public class DockerSandboxRunner implements SandboxRunner {

    static final long PIDS_LIMIT = 128L;
    static final long ONE_CPU_NANO = 1_000_000_000L;

    private final DockerProperties dockerProperties;
    private final DockerClient dockerClient;

    @Autowired
    public DockerSandboxRunner(DockerProperties dockerProperties) {
        this(dockerProperties, createDefaultDockerClient(dockerProperties));
    }

    DockerSandboxRunner(DockerProperties dockerProperties, DockerClient dockerClient) {
        this.dockerProperties = dockerProperties;
        this.dockerClient = dockerClient;
    }

    private static DockerClient createDefaultDockerClient(DockerProperties props) {
        DefaultDockerClientConfig config = DefaultDockerClientConfig.createDefaultConfigBuilder()
                .withDockerHost(props.host())
                .build();
        ApacheDockerHttpClient httpClient = new ApacheDockerHttpClient.Builder()
                .dockerHost(config.getDockerHost())
                .sslConfig(config.getSSLConfig())
                .maxConnections(32)
                .connectionTimeout(Duration.ofSeconds(10))
                .responseTimeout(Duration.ofSeconds(60))
                .build();
        return DockerClientImpl.getInstance(config, httpClient);
    }

    @Override
    public ExecutionResult execute(ExecutionRequest request) {
        Instant started = Instant.now();
        String image = request.config().image();
        int timeoutSeconds = request.config().limits().timeoutSeconds();
        List<String> commandTokens = CommandTokenizer.tokenize(request.config().tests().command());

        String containerId = null;
        try {
            ensureImageAvailable(image);
            makeWorkspaceWritableForSandboxUser(request.workspaceDir());

            HostConfig hostConfig = buildHostConfig(request);
            CreateContainerResponse container = dockerClient.createContainerCmd(image)
                    .withHostConfig(hostConfig)
                    .withUser(dockerProperties.user())
                    .withWorkingDir("/workspace")
                    .withEnv(
                            "HOME=/tmp",
                            "MAVEN_CONFIG=/var/maven/.m2",
                            "MAVEN_OPTS=-Dmaven.repo.local=/var/maven/.m2/repository"
                    )
                    .withCmd(commandTokens)
                    .withAttachStdout(true)
                    .withAttachStderr(true)
                    .exec();
            containerId = container.getId();

            dockerClient.startContainerCmd(containerId).exec();

            LineStreamingLogCallback logCallback = new LineStreamingLogCallback(request);
            dockerClient.logContainerCmd(containerId)
                    .withStdOut(true)
                    .withStdErr(true)
                    .withFollowStream(true)
                    .exec(logCallback);

            WaitContainerResultCallback waitCallback = new WaitContainerResultCallback();
            dockerClient.waitContainerCmd(containerId).exec(waitCallback);

            boolean completedInTime = waitCallback.awaitCompletion(timeoutSeconds, TimeUnit.SECONDS);
            if (!completedInTime) {
                log.warn("Docker container timed out after {}s [submissionId={}, containerId={}]",
                        timeoutSeconds, request.submissionId(), containerId);
                killQuietly(containerId);
                closeQuietly(logCallback);
                return new ExecutionResult(
                        ExecutionStatus.TIMEOUT,
                        -1,
                        true,
                        Duration.between(started, Instant.now()),
                        "Temps d'exécution maximal dépassé (" + timeoutSeconds + "s).");
            }

            // Wait briefly for remaining buffered log frames to flush
            logCallback.awaitCompletion(2, TimeUnit.SECONDS);
            logCallback.flushPending();

            Integer exitCodeObj = waitCallback.awaitStatusCode(5, TimeUnit.SECONDS);
            int exitCode = exitCodeObj != null ? exitCodeObj : -1;
            ExecutionStatus status = exitCode == 0 ? ExecutionStatus.COMPLETED : ExecutionStatus.FAILED;
            return new ExecutionResult(status, exitCode, false, Duration.between(started, Instant.now()), null);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            killQuietly(containerId);
            return new ExecutionResult(
                    ExecutionStatus.ERROR,
                    -1,
                    false,
                    Duration.between(started, Instant.now()),
                    "Exécution Docker interrompue.");
        } catch (Exception ex) {
            log.error("Docker sandbox execution failed [submissionId={}]:", request.submissionId(), ex);
            return new ExecutionResult(
                    ExecutionStatus.ERROR,
                    -1,
                    false,
                    Duration.between(started, Instant.now()),
                    ex.getMessage());
        } finally {
            removeContainerQuietly(containerId);
        }
    }

    HostConfig buildHostConfig(ExecutionRequest request) {
        long memoryBytes = request.config().limits().memoryMb() * 1024L * 1024L;
        String networkMode = resolveNetworkMode(request);

        List<Bind> binds = new ArrayList<>();
        binds.add(new Bind(
                request.workspaceDir().toAbsolutePath().normalize().toString(),
                new Volume("/workspace"),
                AccessMode.rw));

        if (dockerProperties.m2Path() != null && !dockerProperties.m2Path().isBlank()) {
            Path m2Dir = Path.of(dockerProperties.m2Path()).toAbsolutePath().normalize();
            if (Files.isDirectory(m2Dir)) {
                binds.add(new Bind(m2Dir.toString(), new Volume("/var/maven/.m2"), AccessMode.ro));
            }
        }

        return HostConfig.newHostConfig()
                .withMemory(memoryBytes)
                // MemorySwap == Memory disables swap completely in Docker
                .withMemorySwap(memoryBytes)
                .withNanoCPUs(ONE_CPU_NANO)
                .withPidsLimit(PIDS_LIMIT)
                .withNetworkMode(networkMode)
                .withCapDrop(Capability.ALL)
                .withSecurityOpts(List.of("no-new-privileges:true"))
                .withTmpFs(Map.of("/tmp", "rw,noexec,nosuid,size=64m"))
                .withBinds(binds);
    }

    private String resolveNetworkMode(ExecutionRequest request) {
        if (request.config().limits().network() && dockerProperties.allowNetwork()) {
            return "bridge";
        }
        return "none";
    }

    private void ensureImageAvailable(String image) throws InterruptedException {
        try {
            dockerClient.inspectImageCmd(image).exec();
        } catch (NotFoundException ex) {
            log.info("Pulling Docker sandbox image: {}", image);
            dockerClient.pullImageCmd(image).start().awaitCompletion(180, TimeUnit.SECONDS);
        }
    }

    private void makeWorkspaceWritableForSandboxUser(Path workspaceDir) {
        try (var walk = Files.walk(workspaceDir)) {
            walk.forEach(p -> {
                p.toFile().setReadable(true, false);
                if (Files.isDirectory(p)) {
                    p.toFile().setWritable(true, false);
                    p.toFile().setExecutable(true, false);
                }
            });
        } catch (IOException ignored) {
        }
    }

    private void killQuietly(String containerId) {
        if (containerId == null) {
            return;
        }
        try {
            dockerClient.killContainerCmd(containerId).exec();
        } catch (Exception ignored) {
        }
    }

    private void removeContainerQuietly(String containerId) {
        if (containerId == null) {
            return;
        }
        try {
            dockerClient.removeContainerCmd(containerId)
                    .withForce(true)
                    .withRemoveVolumes(true)
                    .exec();
        } catch (Exception ex) {
            log.warn("Failed to remove container {}: {}", containerId, ex.getMessage());
        }
    }

    private void closeQuietly(ResultCallback.Adapter<Frame> callback) {
        try {
            callback.close();
        } catch (IOException ignored) {
        }
    }

    private static final class LineStreamingLogCallback extends ResultCallback.Adapter<Frame> {
        private final ExecutionRequest request;
        private final ByteArrayOutputStream lineBuffer = new ByteArrayOutputStream();

        private LineStreamingLogCallback(ExecutionRequest request) {
            this.request = request;
        }

        @Override
        public synchronized void onNext(Frame frame) {
            if (frame == null || frame.getPayload() == null) {
                return;
            }
            for (byte b : frame.getPayload()) {
                if (b == '\n') {
                    emitLine();
                } else if (b != '\r') {
                    lineBuffer.write(b);
                }
            }
        }

        @Override
        public synchronized void onComplete() {
            flushPending();
            super.onComplete();
        }

        synchronized void flushPending() {
            if (lineBuffer.size() > 0) {
                emitLine();
            }
        }

        private void emitLine() {
            String line = lineBuffer.toString(StandardCharsets.UTF_8);
            lineBuffer.reset();
            if (request.logLineConsumer() != null) {
                request.logLineConsumer().accept(line);
            }
        }
    }
}
