package org.jboss.pnc.jshim.backend.common;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLConnection;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Helper for HTTP connections
 */
public class HttpCommon {

    private static final int CONNECT_TIMEOUT_MILLIS = 10_000;

    private static final int READ_TIMEOUT_MILLIS = 30_000;

    /**
     * Opens HTTP connection with connect and read timeouts set.
     */
    public static URLConnection openConnection(String url) throws IOException {
        URLConnection connection = URI.create(url).toURL().openConnection();
        connection.setConnectTimeout(CONNECT_TIMEOUT_MILLIS);
        connection.setReadTimeout(READ_TIMEOUT_MILLIS);
        return connection;
    }

    /**
     * Download the url into the file, replacing its content
     */
    public static void download(String url, Path file) throws IOException {
        try (InputStream in = openConnection(url).getInputStream()) {
            Files.copy(in, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
