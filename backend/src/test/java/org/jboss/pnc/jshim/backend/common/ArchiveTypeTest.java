package org.jboss.pnc.jshim.backend.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream;
import org.apache.commons.compress.compressors.xz.XZCompressorOutputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ArchiveTypeTest {

    private static final byte[] CONTENT = "hello".getBytes(StandardCharsets.UTF_8);

    @TempDir
    Path tempDir;

    Path file;

    @BeforeEach
    void before() {
        file = tempDir.resolve("download");
    }

    @Test
    void detectZip() throws IOException {
        try (var zip = new ZipOutputStream(Files.newOutputStream(file))) {
            zip.putNextEntry(new ZipEntry("tool/bin/run"));
            zip.write(CONTENT);
            zip.closeEntry();
        }

        assertEquals(ArchiveType.ZIP, ArchiveType.detect(file, "test"));
    }

    @Test
    void detectJarAsZip() throws IOException {
        try (var jar = new JarOutputStream(Files.newOutputStream(file))) {
            jar.putNextEntry(new JarEntry("tool/bin/run"));
            jar.write(CONTENT);
            jar.closeEntry();
        }

        assertEquals(ArchiveType.ZIP, ArchiveType.detect(file, "test"));
    }

    @Test
    void detectTar() throws IOException {
        writeTar(Files.newOutputStream(file));

        assertEquals(ArchiveType.TAR, ArchiveType.detect(file, "test"));
    }

    @Test
    void detectTarGz() throws IOException {
        writeTar(new GZIPOutputStream(Files.newOutputStream(file)));

        assertEquals(ArchiveType.TAR, ArchiveType.detect(file, "test"));
    }

    @Test
    void detectTarBz2() throws IOException {
        writeTar(new BZip2CompressorOutputStream(Files.newOutputStream(file)));

        assertEquals(ArchiveType.TAR, ArchiveType.detect(file, "test"));
    }

    @Test
    void detectTarXz() throws IOException {
        writeTar(new XZCompressorOutputStream(Files.newOutputStream(file)));

        assertEquals(ArchiveType.TAR, ArchiveType.detect(file, "test"));
    }

    @Test
    void rejectCompressedNonTar() throws IOException {
        try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(file))) {
            out.write(CONTENT);
        }

        assertThrows(IOException.class, () -> ArchiveType.detect(file, "test"));
    }

    @Test
    void rejectNonArchive() throws IOException {
        Files.writeString(file, "<html><body>404 Not Found</body></html>");

        assertThrows(IOException.class, () -> ArchiveType.detect(file, "test"));
    }

    @Test
    void rejectIncompleteTarGz() throws IOException {
        writeTar(new GZIPOutputStream(Files.newOutputStream(file)));
        Files.write(file, Arrays.copyOf(Files.readAllBytes(file), 20));

        IOException e = assertThrows(IOException.class, () -> ArchiveType.detect(file, "test"));
        assertTrue(e.getMessage().startsWith("Cannot detect archive type"));
    }

    @Test
    void rejectUnsupportedCompression() throws IOException {
        // zstd magic number; zstd isn't in the supported set
        Files.write(file, HexFormat.of().parseHex("28b52ffd00000000"));

        IOException e = assertThrows(IOException.class, () -> ArchiveType.detect(file, "test"));
        assertTrue(e.getMessage().startsWith("Unsupported compression 'zstd'"));
    }

    private static void writeTar(OutputStream out) throws IOException {
        try (TarArchiveOutputStream tar = new TarArchiveOutputStream(out)) {
            TarArchiveEntry entry = new TarArchiveEntry("tool/bin/run");
            entry.setSize(CONTENT.length);
            tar.putArchiveEntry(entry);
            tar.write(CONTENT);
            tar.closeArchiveEntry();
        }
    }
}
