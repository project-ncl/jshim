package org.jboss.pnc.jshim.backend.common;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import org.apache.commons.compress.archivers.ArchiveException;
import org.apache.commons.compress.archivers.ArchiveStreamFactory;
import org.apache.commons.compress.compressors.CompressorException;
import org.apache.commons.compress.compressors.CompressorStreamFactory;

enum ArchiveType {
    ZIP,
    TAR;

    private static final Set<String> SUPPORTED_COMPRESSORS = Set
            .of(CompressorStreamFactory.GZIP, CompressorStreamFactory.BZIP2, CompressorStreamFactory.XZ);

    /**
     * Detect the archive type from the file contents
     *
     * @param file file to inspect
     * @param source source the file was downloaded from, e.g. a URL
     * @return the archive type
     * @throws IOException if the file is not one of: {@value FilesCommon#SUPPORTED_ARCHIVES}
     */
    static ArchiveType detect(Path file, String source) throws IOException {
        try (InputStream raw = new BufferedInputStream(Files.newInputStream(file))) {
            String compressor = detectCompressor(raw);

            if (compressor == null) {
                return detectArchive(raw, source);
            }

            if (!SUPPORTED_COMPRESSORS.contains(compressor)) {
                throw new IOException(
                        "Unsupported compression '" + compressor + "' in " + source + ". Supported: "
                                + FilesCommon.SUPPORTED_ARCHIVES);
            }

            try (InputStream decompressed = new BufferedInputStream(decompress(compressor, raw, source))) {
                ArchiveType type = detectArchive(decompressed, source);
                if (type == ZIP) {
                    throw new IOException(
                            "Compressed zip archives are not supported: " + source + ". Supported: "
                                    + FilesCommon.SUPPORTED_ARCHIVES);
                }
                return type;
            }
        }
    }

    private static InputStream decompress(String compressor, InputStream in, String source) throws IOException {
        try {
            return new CompressorStreamFactory().createCompressorInputStream(compressor, in);
        } catch (CompressorException e) {
            throw new IOException("Cannot decompress " + compressor + " file: " + source, e);
        }
    }

    /**
     * @return the compressor name, or null if the stream is not compressed
     */
    private static String detectCompressor(InputStream in) {
        try {
            return CompressorStreamFactory.detect(in);
        } catch (CompressorException e) {
            return null;
        }
    }

    /**
     * @return the archive type of the stream
     * @throws IOException if the stream is not a zip or tar archive
     */
    private static ArchiveType detectArchive(InputStream in, String source) throws IOException {
        try {
            return toArchiveType(ArchiveStreamFactory.detect(in), source);
        } catch (ArchiveException e) {
            throw new IOException(
                    "Cannot detect archive type: " + source + ". Supported: " + FilesCommon.SUPPORTED_ARCHIVES,
                    e);
        }
    }

    private static ArchiveType toArchiveType(String archiver, String source) throws IOException {
        return switch (archiver) {
            case ArchiveStreamFactory.ZIP -> ZIP;
            case ArchiveStreamFactory.TAR -> TAR;
            default -> throw new IOException(
                    "Not a zip or (compressed) tar archive: " + source + ". Supported: "
                            + FilesCommon.SUPPORTED_ARCHIVES);
        };
    }
}
