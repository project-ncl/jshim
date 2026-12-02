package org.jboss.pnc.jshim.backend.tools;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;

import org.jboss.pnc.jshim.backend.constants.DefaultConstants;

/**
 * Helpers for tool tests
 */
class TestUtils {

    static Path fakeDownloadedVersion(String tool, String version, String... binFiles) throws IOException {
        Path home = DefaultConstants.getVersionedToolFolder(tool, version);
        Path bin = Files.createDirectories(home.resolve("bin"));

        for (String file : binFiles) {
            Files.createFile(
                    bin.resolve(file),
                    PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwxr-xr-x")));
        }

        return home;
    }
}
