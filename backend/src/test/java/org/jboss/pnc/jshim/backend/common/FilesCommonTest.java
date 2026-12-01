package org.jboss.pnc.jshim.backend.common;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FilesCommonTest {

    @TempDir
    Path tmpDir;

    @AfterEach
    void noStagingFoldersLeft() throws IOException {
        assertEquals(List.of(), stagingFolders());
    }

    @Test
    void downloadAndUnarchiveTarGz() throws Exception {
        Path archive = createToolArchive();
        Path target = tmpDir.resolve("target");

        FilesCommon.downloadAndUnarchive(archive.toUri().toString(), target, null);

        assertTrue(Files.isRegularFile(target.resolve("bin").resolve("tool")));
    }

    @Test
    void downloadAndUnarchiveDetectsTypeFromContent() throws Exception {
        Path tarGz = createToolArchive();

        for (String name : List.of("download", "tool.bin")) {
            Path archive = Files.copy(tarGz, tmpDir.resolve(name));
            Path target = tmpDir.resolve("target-" + name);

            FilesCommon.downloadAndUnarchive(archive.toUri().toString(), target, null);

            assertTrue(Files.isRegularFile(target.resolve("bin").resolve("tool")), name);
        }
    }

    @Test
    void downloadAndUnarchiveZip() throws Exception {
        Path archive = createZip(tmpDir.resolve("tool-1.0.zip"), "tool-1.0/bin/tool");
        Path target = tmpDir.resolve("target");

        FilesCommon.downloadAndUnarchive(archive.toUri().toString(), target, null);

        assertTrue(Files.isRegularFile(target.resolve("bin").resolve("tool")));
    }

    @Test
    void downloadAndUnarchiveFailsOnZipWithoutSingleTopLevelFolder() throws IOException {
        Path archive = createZip(tmpDir.resolve("tool.zip"), "README.txt", "tool-1.0/bin/tool");
        Path target = tmpDir.resolve("target");

        IOException e = assertThrows(
                IOException.class,
                () -> FilesCommon.downloadAndUnarchive(archive.toUri().toString(), target, null));
        assertTrue(e.getMessage().startsWith("Archive must contain a single top-level folder"));
        assertFalse(Files.exists(target));
    }

    @Test
    void downloadAndUnarchiveFailsOnCorruptTarGz() throws IOException {
        Path archive = Files.writeString(tmpDir.resolve("corrupt.tar.gz"), "not an archive");
        Path target = tmpDir.resolve("target");

        assertThrows(
                IOException.class,
                () -> FilesCommon.downloadAndUnarchive(archive.toUri().toString(), target, null));
        assertFalse(Files.exists(target));
    }

    @Test
    void downloadAndUnarchiveFailsOnCorruptZip() throws IOException {
        Path archive = Files.writeString(tmpDir.resolve("corrupt.zip"), "not an archive");
        Path target = tmpDir.resolve("target");

        assertThrows(
                IOException.class,
                () -> FilesCommon.downloadAndUnarchive(archive.toUri().toString(), target, null));
        assertFalse(Files.exists(target));
    }

    @Test
    void downloadAndUnarchiveFailsOnMissingFile() {
        Path archive = tmpDir.resolve("missing.tar.gz");
        Path target = tmpDir.resolve("target");

        assertThrows(
                IOException.class,
                () -> FilesCommon.downloadAndUnarchive(archive.toUri().toString(), target, null));
        assertFalse(Files.exists(target));
    }

    @Test
    void downloadAndUnarchiveFailsOnUnsupportedArchive() throws IOException {
        Path archive = Files.writeString(tmpDir.resolve("tool.rar"), "not an archive");
        Path target = tmpDir.resolve("target");

        assertThrows(
                IOException.class,
                () -> FilesCommon.downloadAndUnarchive(archive.toUri().toString(), target, null));
        assertFalse(Files.exists(target));
    }

    @Test
    void downloadAndUnarchiveDoesNotTouchExistingTarget() throws IOException {
        Path archive = Files.writeString(tmpDir.resolve("corrupt.tar.gz"), "not an archive");
        Path target = tmpDir.resolve("target");
        Path existingFile = Files.createDirectories(target).resolve("existing");
        Files.writeString(existingFile, "keep me");

        assertThrows(
                IOException.class,
                () -> FilesCommon.downloadAndUnarchive(archive.toUri().toString(), target, null));
        assertTrue(Files.exists(existingFile));
    }

    @Test
    void downloadAndUnarchiveWithMatchingChecksum() throws Exception {
        Path archive = createToolArchive();
        Checksum checksum = Checksum.parse("sha256:" + sha256(archive));
        Path target = tmpDir.resolve("target");

        FilesCommon.downloadAndUnarchive(archive.toUri().toString(), target, checksum);

        assertTrue(Files.isRegularFile(target.resolve("bin").resolve("tool")));
    }

    @Test
    void downloadAndUnarchiveFailsOnChecksumMismatch() throws Exception {
        Path archive = createToolArchive();
        Checksum checksum = Checksum.parse("sha256:" + "0".repeat(64));
        Path target = tmpDir.resolve("target");

        assertThrows(
                Checksum.ChecksumMismatchException.class,
                () -> FilesCommon.downloadAndUnarchive(archive.toUri().toString(), target, checksum));
        assertFalse(Files.exists(target));
    }

    @Test
    void downloadAndUnarchiveFailsOnFlatTarGz() throws Exception {
        Path archive = createTarGz("flat", "bin/tool", "README.txt");
        Path target = tmpDir.resolve("target");

        IOException e = assertThrows(
                IOException.class,
                () -> FilesCommon.downloadAndUnarchive(archive.toUri().toString(), target, null));
        assertTrue(e.getMessage().startsWith("Archive must contain a single top-level folder"));
        assertFalse(Files.exists(target));
    }

    @Test
    void downloadAndUnarchiveFailsOnTarGzWithTwoTopLevelFolders() throws Exception {
        Path archive = createTarGz("two-folders", "a/bin/tool", "b/bin/tool");
        Path target = tmpDir.resolve("target");

        IOException e = assertThrows(
                IOException.class,
                () -> FilesCommon.downloadAndUnarchive(archive.toUri().toString(), target, null));
        assertTrue(e.getMessage().startsWith("Archive must contain a single top-level folder"));
        assertFalse(Files.exists(target));
    }

    private Path createTarGz(String name, String... files) throws IOException, InterruptedException {
        Path source = tmpDir.resolve("source-" + name);
        for (String file : files) {
            Path path = source.resolve(file);
            Files.createDirectories(path.getParent());
            Files.writeString(path, "#!/bin/sh\n");
        }

        Path archive = tmpDir.resolve(name + ".tar.gz");
        Process tar = new ProcessBuilder("tar", "czf", archive.toString(), "-C", source.toString(), ".").start();
        assertEquals(0, tar.waitFor());
        return archive;
    }

    private Path createToolArchive() throws IOException, InterruptedException {
        Path sourceFolder = tmpDir.resolve("source");
        Path bin = sourceFolder.resolve("tool-1.0").resolve("bin");
        Files.createDirectories(bin);
        Files.writeString(bin.resolve("tool"), "#!/bin/sh\n");

        Path archive = tmpDir.resolve("tool-1.0.tar.gz");
        Process tar = new ProcessBuilder(
                "tar",
                "czf",
                archive.toString(),
                "-C",
                sourceFolder.toString(),
                "tool-1.0")
                .start();
        assertEquals(0, tar.waitFor());

        return archive;
    }

    /**
     * Hidden staging folders left next to the target
     */
    private List<Path> stagingFolders() throws IOException {
        try (Stream<Path> files = Files.list(tmpDir)) {
            return files.filter(path -> path.getFileName().toString().startsWith(".target-")).toList();
        }
    }

    private static String sha256(Path file) throws IOException, NoSuchAlgorithmException {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
    }

    private static Path createZip(Path archive, String... entries) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(archive))) {
            for (String entry : entries) {
                zip.putNextEntry(new ZipEntry(entry));
                zip.write("#!/bin/sh\n".getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return archive;
    }
}
