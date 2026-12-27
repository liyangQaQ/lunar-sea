package com.lunarsea.mediaadmin;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;
import java.util.List;

/**
 * Local tool configuration for administrator media imports. The admin pages
 * run on the same machine as the media library, so ffmpeg and the existing
 * Python novel importer are invoked as local subprocesses.
 */
@ConfigurationProperties(prefix = "app.media-admin")
public record MediaAdminProperties(
        Path ffmpeg,
        Path pythonExecutable,
        Path pythonPath,
        Path scriptsDir,
        String novelDsn,
        List<Path> allowedVideoRoots
) {
    public MediaAdminProperties {
        allowedVideoRoots = allowedVideoRoots == null
                ? List.of()
                : allowedVideoRoots.stream().filter(path -> path != null).toList();
    }
}
