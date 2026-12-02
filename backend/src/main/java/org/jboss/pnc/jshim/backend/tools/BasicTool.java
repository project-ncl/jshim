package org.jboss.pnc.jshim.backend.tools;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

import org.jboss.pnc.jshim.backend.common.Checksum;
import org.jboss.pnc.jshim.backend.common.FilesCommon;
import org.jboss.pnc.jshim.backend.constants.DefaultConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Encapsulate the logic of how to find the tool commands and where to find the tool folder for a specific version.
 *
 * We tried to minimize the number of methods to implement, providing default values where possible. The static methods
 * aren't "default" method implementations since it's highly unlikely an implementaion will need to override its logic.
 * If that assumption is wrong, move the static method back to a default method.
 *
 * Check out {@link DefaultConstants} for how the tool folder is resolved
 */
public interface BasicTool {
    /**
     * The tool name that will have to match what the user wants to install.
     *
     * @return
     */
    String name();

    /**
     * The path within the specific tool version folder where the binaries are found
     */
    default String binaryFolderName() {
        return "bin";
    }

    /**
     * List all versions downloaded, and their path
     */
    default Map<String, Path> availableVersions() {
        // assumption that all downloaded versions are in <data path>/<tool>/<tool>-<version>
        // see DefaultConstants.getVersionedToolFolder
        return FilesCommon.availableVersionsBasedOnPrefix(DefaultConstants.getToolFolder(name()), name() + "-");
    }

    /**
     * List all the versions we can download. It's kinda hard to implement for every tool so right now the default is
     * to just return nothing.
     * 
     * @return
     */
    default List<String> getDownloadableVersions() {
        return Collections.emptyList();
    }

    /**
     * Get the download url for the version of the application
     *
     * @param version
     * @return
     * @throws UnsupportedOperationException
     */
    String downloadUrl(String version);

    /**
     * Override this method if you want to define an environment variable pointing to the home folder of the tool
     * version
     *
     * @return an optional string which contains the environment variable name to define, which has as value the tool
     *         version home folder
     *         e.g "JAVA_HOME"
     */
    default Optional<String> envVarHomeDefinition() {
        return Optional.empty();
    }

    /**
     * Shims to create and the file each one links to. By default, every executable file in the binary folder.
     *
     * @param home home folder of the tool version
     *
     * @return map of shims and the symlink it should point to
     */
    default Map<String, Path> shims(Path home) {
        Path binaryFolder = home.resolve(binaryFolderName());

        Predicate<Path> isRegularFileAndExecutable = path -> path.toFile().isFile() && path.toFile().canExecute();
        return FilesCommon.nameOfFileAndPathFromFolder(binaryFolder, isRegularFileAndExecutable);
    }

    // *****************************************************************************************************************
    // Static Method Definitions
    // *****************************************************************************************************************
    /**
     * Get the home folder of the tool, given the specific version
     *
     * @param version version of the home folder
     * @return
     */
    static Path homeFolder(BasicTool tool, String version) {
        Map<String, Path> available = tool.availableVersions();

        if (!available.containsKey(version)) {
            throw new RuntimeException(version + " is not found in the tool folder");
        }
        return available.get(version);
    }

    /**
     * Return the name of the shims, and where the shims should symlink to, for that version of the tool. See
     * {@link #shims(Path)}
     *
     * @param version version of the tool
     *
     * @return map of shims and the symlink it should point to
     */
    static Map<String, Path> shimAndSymlink(BasicTool tool, String version) {
        return tool.shims(BasicTool.homeFolder(tool, version));
    }

    /**
     * Shims for the commands, linked to their scripts in the folder. Non-executable scripts are skipped.
     *
     * @param folder folder with the scripts
     * @param commands command name to script file name
     *
     * @return map of shims and the paths they should point to
     */
    static Map<String, Path> executables(Path folder, Map<String, String> commands) {
        Map<String, Path> shims = new LinkedHashMap<>();

        commands.forEach((command, script) -> {
            Path target = folder.resolve(script).toAbsolutePath();
            if (Files.isRegularFile(target) && Files.isExecutable(target)) {
                shims.put(command, target);
            }
        });

        return shims;
    }

    /**
     * Download and unarchive the tool version from {@link #downloadUrl(String)}, or from customUrl if given.
     * Does nothing if the version is already downloaded.
     *
     * @param versionToDownload
     * @param checksum expected checksum of the downloaded archive, or null to skip verification
     * @param customUrl if not null, download from this url instead of {@link #downloadUrl(String)}
     * 
     * @throws IllegalArgumentException if the version can't be downloaded for this tool
     * @throws IOException if the download or unarchiving fails
     * @throws Checksum.ChecksumMismatchException if the downloaded archive doesn't match the checksum
     */
    static void download(BasicTool tool, String versionToDownload, Checksum checksum, String customUrl)
            throws IOException {
        Map<String, Path> availableVersions = tool.availableVersions();

        if (availableVersions.containsKey(versionToDownload)) {
            log().warn(
                    "Version: {} is already present in: {}",
                    versionToDownload,
                    availableVersions.get(versionToDownload));

            if (checksum != null || customUrl != null) {
                log().warn("Checksum/URL not used, version {} is already present", versionToDownload);
            }

            return;
        }

        String downloadUrl = customUrl != null ? customUrl : tool.downloadUrl(versionToDownload);
        if (downloadUrl == null) {
            throw new IllegalArgumentException(
                    "Version " + versionToDownload + " of " + tool.name() + " is not available for download");
        }

        Path toolFolder = DefaultConstants.getToolFolder(tool.name());
        FilesCommon.createFolderAndParent(toolFolder);

        Path toolVersionedFolder = DefaultConstants.getVersionedToolFolder(tool.name(), versionToDownload);
        FilesCommon.downloadAndUnarchive(downloadUrl, toolVersionedFolder, checksum);
    }

    private static Logger log() {
        return LoggerFactory.getLogger(BasicTool.class);
    }
}
