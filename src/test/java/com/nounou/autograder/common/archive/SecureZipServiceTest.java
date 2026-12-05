package com.nounou.autograder.common.archive;

import com.nounou.autograder.common.exception.InvalidArchiveException;
import org.apache.commons.compress.archivers.zip.UnixStat;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SecureZipServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void storesAndExtractsValidZipSafely() throws IOException {
        SecureZipService service = new SecureZipService(new ArchiveProperties(1024 * 1024, 1024 * 1024, 50, 100.0));
        byte[] zipBytes = createSimpleZip("src/Main.java", "public class Main {}");

        Path storedZip = tempDir.resolve("stored/valid.zip");
        service.validateAndStoreZip(new ByteArrayInputStream(zipBytes), storedZip);
        assertThat(Files.exists(storedZip)).isTrue();

        Path extractDir = tempDir.resolve("extracted");
        service.extractSecurely(storedZip, extractDir);
        assertThat(Files.readString(extractDir.resolve("src/Main.java"))).isEqualTo("public class Main {}");
    }

    @Test
    void rejectsZipSlipTraversal() throws IOException {
        SecureZipService service = new SecureZipService(new ArchiveProperties(1024 * 1024, 1024 * 1024, 50, 100.0));
        byte[] evilZip = createSimpleZip("../../evil.txt", "pwned");

        Path storedZip = tempDir.resolve("evil-zipslip.zip");
        assertThatThrownBy(() -> service.validateAndStoreZip(new ByteArrayInputStream(evilZip), storedZip))
                .isInstanceOf(InvalidArchiveException.class)
                .hasMessageContaining("Zip Slip");
        assertThat(Files.exists(storedZip)).isFalse();
    }

    @Test
    void rejectsUnixSymlinkInZip() throws IOException {
        SecureZipService service = new SecureZipService(new ArchiveProperties(1024 * 1024, 1024 * 1024, 50, 100.0));
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipArchiveOutputStream zos = new ZipArchiveOutputStream(baos)) {
            ZipArchiveEntry symlink = new ZipArchiveEntry("secret-link");
            symlink.setUnixMode(UnixStat.LINK_FLAG | 0777);
            zos.putArchiveEntry(symlink);
            zos.write("/etc/passwd".getBytes(StandardCharsets.UTF_8));
            zos.closeArchiveEntry();
        }

        Path storedZip = tempDir.resolve("symlink.zip");
        assertThatThrownBy(() -> service.validateAndStoreZip(new ByteArrayInputStream(baos.toByteArray()), storedZip))
                .isInstanceOf(InvalidArchiveException.class)
                .hasMessageContaining("lien symbolique");
    }

    @Test
    void rejectsExcessiveEntryCount() throws IOException {
        SecureZipService service = new SecureZipService(new ArchiveProperties(1024 * 1024, 1024 * 1024, 3, 100.0));
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            for (int i = 0; i < 4; i++) {
                zos.putNextEntry(new ZipEntry("file" + i + ".txt"));
                zos.write("hi".getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
        }

        Path storedZip = tempDir.resolve("too-many.zip");
        assertThatThrownBy(() -> service.validateAndStoreZip(new ByteArrayInputStream(baos.toByteArray()), storedZip))
                .isInstanceOf(InvalidArchiveException.class)
                .hasMessageContaining("trop de fichiers");
    }

    @Test
    void rejectsUncompressedSizeExceedingLimit() throws IOException {
        SecureZipService service = new SecureZipService(new ArchiveProperties(1024 * 1024, 100, 50, 100.0));
        byte[] largePayload = "A".repeat(250).getBytes(StandardCharsets.UTF_8);
        byte[] zipBytes = createSimpleZip("big.txt", new String(largePayload, StandardCharsets.UTF_8));

        Path storedZip = tempDir.resolve("too-big-uncompressed.zip");
        assertThatThrownBy(() -> service.validateAndStoreZip(new ByteArrayInputStream(zipBytes), storedZip))
                .isInstanceOf(InvalidArchiveException.class)
                .hasMessageContaining("taille décompressée");
    }

    private byte[] createSimpleZip(String entryName, String content) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            zos.putNextEntry(new ZipEntry(entryName));
            zos.write(content.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        return baos.toByteArray();
    }
}
