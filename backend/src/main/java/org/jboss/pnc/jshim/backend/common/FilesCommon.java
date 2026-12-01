package org.jboss.pnc.jshim.backend.common;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.function.Predicate;

import org.apache.commons.io.FileUtils;

import lombok.extern.slf4j.Slf4j;

/**
 * Helper methods for files
 */
@Slf4j
public class FilesCommon {

    /**
     * Archive types {@link #downloadAndUnarchive} can extract
     */
    public static final String SUPPORTED_ARCHIVES = "zip, tar, tar.gz, tar.bz2, tar.xz";

    public static LinkedHashMap<String, Path> nameOfFileAndPathFromFolder(Path folder, Predicate<Path> predicate) {
        LinkedHashMap<String, Path> fileToPath = new LinkedHashMap<>();

        boolean errors = checkForFolderErrors(folder);

        if (errors) {
            return fileToPath;
        }

        File[] files = folder.toFile().listFiles();
        if (files == null) {
            throw new RuntimeException("Path " + folder + " is not a directory");
        }

        for (File file : files) {
            Path path = file.toPath();
            if (predicate.test(path)) {
                // TODO: document the absolute path?
                fileToPath.put(path.getFileName().toString(), path.toAbsolutePath());
            }
        }

        return fileToPath;
    }

    /**
     * Helper method to handle cases where the version inside of a folder is of type {prefix}-{version}
     *
     * @param folder
     * @param prefix
     * @return
     */
    public static LinkedHashMap<String, Path> availableVersionsBasedOnPrefix(Path folder, String prefix) {

        LinkedHashMap<String, Path> versions = new LinkedHashMap<>();
        // I added the not symbolic link to handle JDK versions in /var/lib/jvm
        Predicate<Path> folderThatBeginWithPrefix = path -> path.toFile().isDirectory()
                && !Files.isSymbolicLink(path)
                && path.getFileName().toString().startsWith(prefix);

        LinkedHashMap<String, Path> versionFolders = nameOfFileAndPathFromFolder(folder, folderThatBeginWithPrefix);

        versionFolders.forEach((versionFolder, path) -> {
            versions.put(versionFolder.replace(prefix, ""), path);
        });

        return versions;
    }

    /**
     * Just runs sanity check on that folder.
     *
     * @param folder
     */
    private static boolean checkForFolderErrors(Path folder) {

        if (folder == null) {
            log.warn("Folder is null");
            return true;
        }

        if (!Files.exists(folder)) {
            log.warn("Folder {} doesn't exist", folder);
            return true;
        }

        File binaryFolderFile = folder.toFile();

        if (!binaryFolderFile.isDirectory()) {
            log.warn("{} is not a directory!", folder);
            return true;
        }

        return false;
    }

    /**
     * Simple helper method to create a folder and parents if it doesn't already exist
     *
     * @param folder
     */
    public static void createFolderAndParent(Path folder) {

        if (Files.exists(folder)) {
            // do nothing if folder already exists
            return;
        }

        folder.toFile().mkdirs();
    }

    /**
     * Download the url, unarchive it and put it in the target folder.
     *
     * Extracts into a hidden staging folder next to the target, then renames it to the target,
     * so the target is never half-written.
     * If anything fails (e.g. a checksum mismatch), the target isn't created.
     *
     * @param downloadUrl
     * @param target
     * @param checksum expected checksum of the downloaded archive, or null to skip verification
     * 
     * @throws IOException if the archive type is not supported, the archive doesn't contain a single top-level
     *         folder, or the download or unarchiving fails
     * @throws Checksum.ChecksumMismatchException if the downloaded archive doesn't match the checksum
     */
    public static void downloadAndUnarchive(String downloadUrl, Path target, Checksum checksum) throws IOException {
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Target folder already exists: " + target);
        }

        File tempFile = null;
        // next to the target, so it's on the same filesystem and can be renamed to the target in one step
        Path staging = Files.createTempDirectory(target.toAbsolutePath().getParent(), "." + target.getFileName() + "-");

        try {
            tempFile = Files.createTempFile("temp-download-", ".archive").toFile();
            log.info("Downloading: {}", downloadUrl);

            try {
                HttpCommon.download(downloadUrl, tempFile.toPath());
            } catch (IOException e) {
                throw new IOException("Failed to download " + downloadUrl + ": " + e, e);
            }

            if (checksum != null) {
                log.info("Verifying {} checksum", checksum.getAlgorithm());
                checksum.verify(tempFile.toPath());
                log.info("Checksum OK: {}", checksum);
            }

            ArchiveType archiveType = ArchiveType.detect(tempFile.toPath(), downloadUrl);
            log.info("Unarchiving {} to: {}", archiveType, target);

            if (archiveType == ArchiveType.TAR) {
                runProcess(staging, "tar", "xf", tempFile.getAbsolutePath());
            } else {
                runProcess(staging, "unzip", tempFile.getAbsolutePath());
            }

            // the archive's single top-level folder becomes the target
            File[] files = staging.toFile().listFiles();

            if (files == null || files.length != 1
                    || !Files.isDirectory(files[0].toPath(), LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Archive must contain a single top-level folder: " + downloadUrl);
            }

            moveAtomically(files[0].toPath(), target);
        } finally {
            if (tempFile != null) {
                tempFile.delete();
            }

            FileUtils.deleteQuietly(staging.toFile());
        }
    }

    /**
     * Rename the extracted folder to the target in one step.
     * Fails if another process installed the same target in the meantime.
     */
    private static void moveAtomically(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            if (Files.isDirectory(target, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException(target + " was installed by another process during this download", e);
            }
            throw e;
        }
    }

    /**
     * Run an external command in the working directory and wait for it to finish.
     */
    private static void runProcess(Path workingDirectory, String... command) throws IOException {
        Process process = new ProcessBuilder(command).directory(workingDirectory.toFile())
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.INHERIT)
                .start();

        int exitCode;
        try {
            exitCode = process.waitFor();
        } catch (InterruptedException e) {
            process.destroy();
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while running " + command[0], e);
        }

        if (exitCode != 0) {
            throw new IOException(command[0] + " failed with exit code " + exitCode);
        }
    }

    public static ArrayList<String[]> tsvr(File toRead) {

        ArrayList<String[]> Data = new ArrayList<>(); //initializing a new ArrayList out of String[]'s

        try (BufferedReader TSVReader = new BufferedReader(new FileReader(toRead))) {
            String line = null;
            while ((line = TSVReader.readLine()) != null) {
                String[] lineItems = line.split("\t"); //splitting the line and adding its items in String[]
                Data.add(lineItems); //adding the splitted line array to the ArrayList
            }
        } catch (Exception e) {
            System.out.println("Something went wrong");
        }
        return Data;
    }

    /**
     * Get the folder where this program's jar is located
     * 
     * @return path of jar
     */
    public static Path getJarFolder() {
        try {
            return Path.of(
                    new File(
                            FilesCommon.class.getProtectionDomain()
                                    .getCodeSource()
                                    .getLocation()
                                    .toURI())
                            .getParent());
        } catch (URISyntaxException e) {
            log.error("Couldn't find the folder where this jar is located");
            throw new RuntimeException(e);
        }
    }
}
