package com.nounou.autograder.execution;

import com.github.dockerjava.api.model.AccessMode;
import com.github.dockerjava.api.model.Bind;
import com.github.dockerjava.api.model.Capability;
import com.github.dockerjava.api.model.HostConfig;
import com.nounou.autograder.assignment.AssignmentConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DockerSandboxRunnerTest {

    @TempDir
    Path tempDir;

    @Test
    void buildsHardenedHostConfigWithAllSecurityLimits() throws Exception {
        Path workspace = Files.createDirectories(tempDir.resolve("ws"));
        Path m2 = Files.createDirectories(tempDir.resolve("m2"));

        DockerProperties props = new DockerProperties("unix:///var/run/docker.sock", m2.toString(), "1000:1000", false);
        DockerSandboxRunner runner = new DockerSandboxRunner(props, null);

        AssignmentConfig config = new AssignmentConfig(
                "java",
                "maven:3.9-eclipse-temurin-21",
                new AssignmentConfig.TestsConfig("mvn -o -q test", "target/surefire-reports"),
                List.of(new AssignmentConfig.GradingRule("testAdd", 5.0)),
                new AssignmentConfig.LimitsConfig(30, 256, true) // network=true requested, but server allowNetwork=false
        );

        HostConfig hostConfig = runner.buildHostConfig(new ExecutionRequest(1L, workspace, config, line -> {}));

        long expectedBytes = 256L * 1024L * 1024L;
        assertThat(hostConfig.getMemory()).isEqualTo(expectedBytes);
        assertThat(hostConfig.getMemorySwap()).isEqualTo(expectedBytes);
        assertThat(hostConfig.getNanoCPUs()).isEqualTo(1_000_000_000L);
        assertThat(hostConfig.getPidsLimit()).isEqualTo(128L);
        assertThat(hostConfig.getNetworkMode()).isEqualTo("none");
        assertThat(Arrays.asList(hostConfig.getCapDrop())).contains(Capability.ALL);
        assertThat(hostConfig.getSecurityOpts()).contains("no-new-privileges:true");
        assertThat(hostConfig.getTmpFs()).containsKey("/tmp");

        Bind m2Bind = Arrays.stream(hostConfig.getBinds())
                .filter(b -> b.getVolume().getPath().equals("/var/maven/.m2"))
                .findFirst()
                .orElseThrow();
        assertThat(m2Bind.getAccessMode()).isEqualTo(AccessMode.ro);
    }
}
