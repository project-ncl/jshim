package org.jboss.pnc.jshim.cli;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;

import org.apache.commons.io.FileUtils;
import org.jboss.pnc.jshim.backend.common.Checksum;
import org.jboss.pnc.jshim.backend.common.FilesCommon;
import org.jboss.pnc.jshim.backend.common.HomeFolder;
import org.jboss.pnc.jshim.backend.common.Hook;
import org.jboss.pnc.jshim.backend.common.NameAndVersion;
import org.jboss.pnc.jshim.backend.constants.DefaultConstants;
import org.jboss.pnc.jshim.backend.tools.BasicTool;
import org.jboss.pnc.jshim.backend.tools.ToolFactory;

import lombok.extern.slf4j.Slf4j;
import picocli.CommandLine;
import picocli.CommandLine.ExitCode;

/**
 * Commands return {@link ExitCode#OK} on success and {@link ExitCode#SOFTWARE} if anything failed.
 * Commands taking several tool@version arguments still process all of them, but fail if any one of them failed.
 */
@CommandLine.Command(
        subcommands = {
                Tool.ListSupported.class,
                Tool.ListAvailableLocal.class,
                Tool.ListAvailableDownload.class,
                Tool.Download.class,
                Tool.Copy.class,
                Tool.Use.class, },
        name = "tool",
        description = "tool subcommand")
@Slf4j
public class Tool {

    @CommandLine.Command(
            name = "list-supported",
            description = "list supported tools")
    public static class ListSupported implements Runnable {
        @Override
        public void run() {
            for (String toolName : ToolFactory.getToolsMap().keySet()) {
                System.out.println(toolName);
            }
        }
    }

    @CommandLine.Command(
            name = "list-versions-local",
            description = "List available versions already downloaded or in the tools folder")
    public static class ListAvailableLocal implements Callable<Integer> {

        @CommandLine.Parameters(
                arity = "1",
                paramLabel = "tool",
                description = "Specify the tool name")
        String toolName;

        @Override
        public Integer call() {
            try {
                BasicTool tool = ToolFactory.getTool(toolName);
                Set<String> versions = tool.availableVersions().keySet();
                for (String version : versions) {
                    System.out.println(version);
                }
                return ExitCode.OK;
            } catch (ToolFactory.ToolNotFoundException e) {
                log.error("Tool {} is not supported", toolName);
            } catch (RuntimeException f) {
                log.error(f.getMessage());
            }
            return ExitCode.SOFTWARE;
        }
    }

    @CommandLine.Command(
            name = "list-versions-download",
            description = "List available versions we can download")
    public static class ListAvailableDownload implements Callable<Integer> {

        @CommandLine.Parameters(
                arity = "1",
                paramLabel = "tool",
                description = "Specify the tool name")
        String toolName;

        @Override
        public Integer call() {

            try {
                BasicTool tool = ToolFactory.getTool(toolName);
                List<String> downloadableVersions = tool.getDownloadableVersions();
                Set<String> downloaded = tool.availableVersions().keySet();

                for (String version : downloadableVersions) {
                    if (downloaded.contains(version)) {
                        System.out.println("* " + version);
                    } else {
                        System.out.println("  " + version);
                    }
                }

                System.out.println("\n* versions are already downloaded locally\n");
                return ExitCode.OK;
            } catch (ToolFactory.ToolNotFoundException e) {
                log.error("Tool {} is not supported", toolName);
            } catch (RuntimeException f) {
                log.error(f.getMessage());
            }
            return ExitCode.SOFTWARE;
        }
    }

    @CommandLine.Command(
            name = "download",
            description = "Download the tool's version")
    public static class Download implements Callable<Integer> {

        @CommandLine.Parameters(
                arity = "1",
                paramLabel = "tool@version",
                description = "Specify the tool name and version")
        String toolNameAndVersion;

        @CommandLine.Option(
                names = { "--checksum" },
                paramLabel = "<algorithm>:<hex>",
                description = "Expected checksum of the downloaded archive, e.g. sha256:<hex>. On mismatch, the download fails and nothing is installed")
        String checksum;

        @CommandLine.Option(
                names = { "--url" },
                description = "Download from this URL instead of the tool's default download URL. Must point to an archive ("
                        + FilesCommon.SUPPORTED_ARCHIVES + ") with a single top-level folder")
        String url;

        @Override
        public Integer call() {

            try {
                NameAndVersion.NameAndVersionInfo nameAndVersionInfo = NameAndVersion.parseString(toolNameAndVersion);
                Checksum expectedChecksum = checksum == null ? null : Checksum.parse(checksum);

                BasicTool tool = ToolFactory.getTool(nameAndVersionInfo.getName());

                BasicTool.download(tool, nameAndVersionInfo.getVersion(), expectedChecksum, url);

                Hook.runPostDownloadHookScript(tool, nameAndVersionInfo.getVersion());
                return ExitCode.OK;
            } catch (ToolFactory.ToolNotFoundException e) {
                log.error("Tool is not supported");
            } catch (IOException | RuntimeException f) {
                log.error(f.getMessage());
            }
            return ExitCode.SOFTWARE;
        }
    }

    @CommandLine.Command(
            name = "use",
            description = "select which tool version to use")
    public static class Use implements Callable<Integer> {

        @CommandLine.Parameters(
                arity = "1..*",
                paramLabel = "tool@version",
                description = "Specify the tool name and version")
        String[] toolNameAndVersions;

        @Override
        public Integer call() {
            boolean failed = false;

            for (String toolNameAndVersion : toolNameAndVersions) {
                try {
                    NameAndVersion.NameAndVersionInfo nameAndVersionInfo = NameAndVersion
                            .parseString(toolNameAndVersion);

                    BasicTool tool = ToolFactory.getTool(nameAndVersionInfo.getName());
                    Map<String, Path> availableVersions = tool.availableVersions();

                    if (!availableVersions.containsKey(nameAndVersionInfo.getVersion())) {
                        log.error(
                                "Version {} not present in the downloaded folder: {}",
                                nameAndVersionInfo.getVersion(),
                                DefaultConstants.getToolFolder(tool.name()));
                        failed = true;
                        continue;
                    }

                    Map<String, Path> shimAndSymlink = BasicTool.shimAndSymlink(tool, nameAndVersionInfo.getVersion());
                    if (shimAndSymlink.isEmpty()) {
                        log.error(
                                "No executables found in {}",
                                availableVersions.get(nameAndVersionInfo.getVersion()));
                        failed = true;
                        continue;
                    }

                    Path shimFolder = DefaultConstants.getShimFolder();
                    FilesCommon.createFolderAndParent(shimFolder);

                    for (Map.Entry<String, Path> entry : shimAndSymlink.entrySet()) {

                        // delete existing symlink if present
                        Path shim = shimFolder.resolve(entry.getKey());
                        Files.deleteIfExists(shim);

                        log.info("Setting '{}' to path '{}'", entry.getKey(), entry.getValue());
                        Files.createSymbolicLink(shim, entry.getValue());
                    }
                    HomeFolder.setEnvironmentVariableHome(tool, nameAndVersionInfo.getVersion());

                } catch (ToolFactory.ToolNotFoundException e) {
                    log.error("Tool is not supported");
                    failed = true;
                } catch (IOException | RuntimeException f) {
                    log.error(f.getMessage());
                    failed = true;
                }
            }

            log.info("=>  Add '{}' to your shell's path!", DefaultConstants.getShimFolder());
            return failed ? ExitCode.SOFTWARE : ExitCode.OK;
        }
    }

    @CommandLine.Command(
            name = "copy",
            description = "Copy the tool's versioned folder to another folder. This can be used to setup a different JSHIM_DATA_PATH with only the required tool's version needed")
    public static class Copy implements Callable<Integer> {

        @CommandLine.Option(
                names = { "--new-folder" },
                required = true,
                description = "Specify the folder where to copy the tool's version")
        String newFolder;

        @CommandLine.Parameters(
                arity = "1..*",
                paramLabel = "tool@version",
                description = "Specify the tool name and version")
        String[] toolNameAndVersions;

        @Override
        public Integer call() {
            boolean failed = false;

            for (String toolNameAndVersion : toolNameAndVersions) {
                try {

                    NameAndVersion.NameAndVersionInfo nameAndVersionInfo = NameAndVersion
                            .parseString(toolNameAndVersion);

                    BasicTool tool = ToolFactory.getTool(nameAndVersionInfo.getName());
                    Map<String, Path> availableVersions = tool.availableVersions();
                    if (!availableVersions.containsKey(nameAndVersionInfo.getVersion())) {
                        log.error(
                                "Version {} not present in the downloaded folder: {}",
                                nameAndVersionInfo.getVersion(),
                                DefaultConstants.getToolFolder(tool.name()));
                        failed = true;
                        continue;
                    }

                    Path currentToolVersion = availableVersions.get(nameAndVersionInfo.getVersion());

                    Path newPath = DefaultConstants.getVersionedToolFolder(
                            Path.of(newFolder),
                            nameAndVersionInfo.getName(),
                            nameAndVersionInfo.getVersion());
                    FilesCommon.createFolderAndParent(newPath);
                    FileUtils.copyDirectory(currentToolVersion.toFile(), newPath.toFile());
                } catch (ToolFactory.ToolNotFoundException e) {
                    log.error("Tool is not supported");
                    failed = true;
                } catch (IOException | RuntimeException f) {
                    log.error(f.getMessage());
                    failed = true;
                }
            }
            return failed ? ExitCode.SOFTWARE : ExitCode.OK;
        }
    }
}
