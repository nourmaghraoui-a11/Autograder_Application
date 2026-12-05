package com.nounou.autograder.common.archive;

import com.nounou.autograder.common.exception.InvalidArchiveException;
import org.apache.commons.compress.archivers.zip.UnixStat;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Validates, stores, and extracts ZIP archives with strict protections against
 * Zip Slip, Unix symlinks, excessive entry counts, and Zip Bombs.
 */
@Service
@EnableConfigurationProperties({ArchiveProperties.class, StorageProperties.class})
public class SecureZipService {

    private static final int BUFFER_SIZE = 8192;
    private static final long RATIO_CHECK_THRESHOLD_BYTES = 1024L * 1024L;

    private final ArchiveProperties properties;

    public SecureZipService(ArchiveProperties properties) {
        this.properties = properties;
    }

    /**
     * Buffers an uploaded stream into a temporary file within compressed size bounds,
     * validates all ZIP entries (no symlinks, no Zip Slip, bounded uncompressed size and entry count),
     * and moves the validated archive atomically to {@code destinationZip}.
     */
    public void validateAndStoreZip(InputStream inputStream, Path destinationZip) {
        Path tempZip = null;
        try {
            Files.createDirectories(destinationZip.toAbsolutePath().normalize().getParent());
            tempZip = Files.createTempFile("autograder-upload-", ".zip");

            long copiedBytes = copyWithByteLimit(inputStream, tempZip, properties.maxCompressedBytes());
            if (copiedBytes == 0) {
                throw new InvalidArchiveException("L'archive ZIP fournie est vide.");
            }

            // Validate archive contents without writing extracted files
            processArchive(tempZip, null, null);
            Files.move(tempZip, destinationZip, StandardCopyOption.REPLACE_EXISTING);
        } catch (InvalidArchiveException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new InvalidArchiveException("Impossible de traiter l'archive ZIP téléversée.", ex);
        } finally {
            if (tempZip != null) {
                try {
                    Files.deleteIfExists(tempZip);
                } catch (IOException ignored) {
                }
            }
        }
    }

    /**
     * Validates and extracts {@code zipPath} into {@code targetDirectory}, rolling back
     * extracted files if any entry fails security checks.
     */
    public void extractSecurely(Path zipPath, Path targetDirectory) {
        Path normalizedRoot = targetDirectory.toAbsolutePath().normalize();
        try {
            Files.createDirectories(normalizedRoot);
            processArchive(zipPath, normalizedRoot, null);
        } catch (InvalidArchiveException ex) {
            deleteRecursivelyQuietly(normalizedRoot);
            throw ex;
        } catch (IOException ex) {
            deleteRecursivelyQuietly(normalizedRoot);
            throw new InvalidArchiveException("Impossible d'extraire l'archive ZIP de façon sécurisée.", ex);
        }
    }

    /**
     * Reads text files matching {@code extension} (e.g. ".java") directly from a validated ZIP archive
     * without extracting to disk, enforcing all archive security checks.
     */
    public Map<String, String> readTextFiles(Path zipPath, String extension) {
        Map<String, String> collected = new LinkedHashMap<>();
        String normalizedExt = extension.toLowerCase(Locale.ROOT);
        processArchive(zipPath, null, (entry, contentBytes) -> {
            String name = entry.getName();
            if (name.toLowerCase(Locale.ROOT).endsWith(normalizedExt)) {
                collected.put(name, new String(contentBytes, StandardCharsets.UTF_8));
            }
        });
        return collected;
    }

    public static void deleteRecursivelyQuietly(Path root) {
        if (root == null || !Files.exists(root)) {
            return;
        }
        try (var walk = Files.walk(root)) {
            walk.sorted((a, b) -> b.compareTo(a))
                    .forEach(path -> {
                        try {
                            Files.deleteIfExists(path);
                        } catch (IOException ignored) {
                        }
                    });
        } catch (IOException ignored) {
        }
    }

    private void processArchive(Path zipPath, Path extractRoot, EntryBytesConsumer consumer) {
        Path validationRoot = extractRoot != null
                ? extractRoot
                : Path.of("/tmp/autograder-zip-virtual-root").toAbsolutePath().normalize();

        try (ZipFile zipFile = ZipFile.builder().setPath(zipPath).get()) {
            Enumeration<ZipArchiveEntry> entries = zipFile.getEntries();
            int entryCount = 0;
            long totalUncompressed = 0;
            byte[] buffer = new byte[BUFFER_SIZE];

            while (entries.hasMoreElements()) {
                ZipArchiveEntry entry = entries.nextElement();
                entryCount++;
                if (entryCount > properties.maxEntries()) {
                    throw new InvalidArchiveException(String.format(
                            "L'archive contient trop de fichiers (maximum autorisé : %d).",
                            properties.maxEntries()));
                }

                if (isSymlink(entry)) {
                    throw new InvalidArchiveException(String.format(
                            "L'archive contient un lien symbolique interdit : '%s'.",
                            entry.getName()));
                }

                Path safeTarget = resolveSafeEntryPath(validationRoot, entry.getName());

                if (entry.isDirectory()) {
                    if (extractRoot != null) {
                        Files.createDirectories(safeTarget);
                    }
                    continue;
                }

                if (extractRoot != null) {
                    Files.createDirectories(safeTarget.getParent());
                }

                try (InputStream entryStream = zipFile.getInputStream(entry);
                     OutputStream out = extractRoot != null ? Files.newOutputStream(safeTarget) : null) {
                    java.io.ByteArrayOutputStream collected = consumer != null ? new java.io.ByteArrayOutputStream() : null;
                    long entryBytes = 0;
                    int read;
                    while ((read = entryStream.read(buffer)) != -1) {
                        entryBytes += read;
                        totalUncompressed += read;
                        if (totalUncompressed > properties.maxUncompressedBytes()) {
                            throw new InvalidArchiveException(String.format(
                                    "La taille décompressée de l'archive dépasse la limite autorisée (%d octets).",
                                    properties.maxUncompressedBytes()));
                        }
                        if (entryBytes > RATIO_CHECK_THRESHOLD_BYTES) {
                            long compressed = Math.max(1L, entry.getCompressedSize());
                            double ratio = (double) entryBytes / (double) compressed;
                            if (ratio > properties.maxCompressionRatio()) {
                                throw new InvalidArchiveException(
                                        "Ratio de compression suspect détecté dans l'archive (protection Zip Bomb).");
                            }
                        }
                        if (out != null) {
                            out.write(buffer, 0, read);
                        }
                        if (collected != null) {
                            collected.write(buffer, 0, read);
                        }
                    }
                    if (consumer != null) {
                        consumer.accept(entry, collected.toByteArray());
                    }
                }
            }
        } catch (InvalidArchiveException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new InvalidArchiveException("Le fichier fourni n'est pas une archive ZIP valide.", ex);
        }
    }

    private boolean isSymlink(ZipArchiveEntry entry) {
        return entry.isUnixSymlink()
                || (entry.getUnixMode() & UnixStat.FILE_TYPE_FLAG) == UnixStat.LINK_FLAG;
    }

    private Path resolveSafeEntryPath(Path root, String entryName) {
        if (entryName == null || entryName.isBlank()) {
            throw new InvalidArchiveException("Nom d'entrée vide détecté dans l'archive ZIP.");
        }
        if (entryName.indexOf('\0') >= 0 || entryName.contains("\\")) {
            throw new InvalidArchiveException(String.format(
                    "Chemin non autorisé dans l'archive ZIP : '%s'.", entryName));
        }
        if (entryName.startsWith("/")) {
            throw new InvalidArchiveException(String.format(
                    "Chemin absolu interdit dans l'archive ZIP : '%s'.", entryName));
        }
        for (String segment : entryName.split("/")) {
            if ("..".equals(segment)) {
                throw new InvalidArchiveException(String.format(
                        "Tentative de traversée de répertoire (Zip Slip) détectée : '%s'.", entryName));
            }
        }
        Path resolved = root.resolve(entryName).normalize();
        if (!resolved.startsWith(root)) {
            throw new InvalidArchiveException(String.format(
                    "Tentative de traversée de répertoire (Zip Slip) détectée : '%s'.", entryName));
        }
        return resolved;
    }

    private long copyWithByteLimit(InputStream in, Path target, long maxBytes) throws IOException {
        byte[] buffer = new byte[BUFFER_SIZE];
        long total = 0;
        try (OutputStream out = Files.newOutputStream(target)) {
            int read;
            while ((read = in.read(buffer)) != -1) {
                total += read;
                if (total > maxBytes) {
                    throw new InvalidArchiveException(String.format(
                            "La taille compressée de l'archive dépasse la limite autorisée (%d octets).",
                            maxBytes));
                }
                out.write(buffer, 0, read);
            }
        }
        return total;
    }

    @FunctionalInterface
    private interface EntryBytesConsumer {
        void accept(ZipArchiveEntry entry, byte[] contentBytes);
    }
}
