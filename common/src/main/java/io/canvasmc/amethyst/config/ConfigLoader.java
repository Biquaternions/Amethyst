package io.canvasmc.amethyst.config;

import io.canvasmc.amethyst.AmethystUtils;
import java.io.IOException;
import java.io.Reader;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

public final class ConfigLoader {

    public static final String FILE_NAME = "config.yml";

    private static final String NOODLE_URL = "noodle-url";
    private static final String VIEWER_URL = "viewer-url";
    private static final String TOKEN = "token";
    private static final String AUTO_UPLOAD = "auto-upload";

    private static final String DEFAULT_FILE = """
        # where finished profiles are uploaded to
        noodle-url: https://noodle.canvasmc.io
        # where an uploaded profile is opened
        viewer-url: https://amethyst.canvasmc.io
        # an API token from the panel, empty uploads anonymously
        token: ""
        # false keeps every profile as a file in this folder
        auto-upload: true
        """;

    private static final Set<PosixFilePermission> OWNER_ONLY = PosixFilePermissions.fromString("rw-------");

    private ConfigLoader() {
    }

    public static AmethystConfig load(final Path directory) {
        final Path file = directory.resolve(FILE_NAME);
        if (Files.notExists(file)) {
            writeDefaults(directory, file);
            return AmethystConfig.DEFAULT;
        }

        final Object loaded;
        try (final Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            loaded = new Yaml(new SafeConstructor(new LoaderOptions())).load(reader);
        } catch (final IOException | RuntimeException thrown) {
            AmethystUtils.LOGGER.warn("Couldn't read {}, using the defaults: {}", file, thrown.getMessage());
            return AmethystConfig.DEFAULT;
        }

        final Map<?, ?> values;
        if (loaded == null) {
            // an empty file, every key falls back on its own
            values = Map.of();
        }
        else if (loaded instanceof Map<?, ?> map) {
            values = map;
        }
        else {
            AmethystUtils.LOGGER.warn("{} isn't a list of keys and values, using the defaults", file);
            return AmethystConfig.DEFAULT;
        }

        final AmethystConfig defaults = AmethystConfig.DEFAULT;
        return new AmethystConfig(
            url(values, NOODLE_URL, defaults.noodleUrl(), file),
            url(values, VIEWER_URL, defaults.viewerUrl(), file),
            token(values, defaults.token(), file),
            bool(values, AUTO_UPLOAD, defaults.autoUpload(), file)
        );
    }

    private static void writeDefaults(final Path directory, final Path file) {
        try {
            Files.createDirectories(directory);
            final boolean posix = file.getFileSystem().supportedFileAttributeViews().contains("posix");
            // created owner only from the start, so the token is never readable by others for a moment
            final FileAttribute<?>[] attributes = posix
                ? new FileAttribute<?>[] {PosixFilePermissions.asFileAttribute(OWNER_ONLY)}
                : new FileAttribute<?>[0];
            Files.createFile(file, attributes);
            try {
                Files.writeString(file, DEFAULT_FILE, StandardCharsets.UTF_8);
            } catch (final IOException | RuntimeException thrown) {
                // a half written file would warn about every key on each load
                Files.deleteIfExists(file);
                throw thrown;
            }
        } catch (final FileAlreadyExistsException _) {
            // someone else wrote it in between, its theirs
        } catch (final IOException | RuntimeException thrown) {
            AmethystUtils.LOGGER.warn("Couldn't write the default {}: {}", file, thrown.getMessage());
        }
    }

    private static URI url(final Map<?, ?> values, final String key, final URI fallback, final Path file) {
        final Object value = values.get(key);
        if (value instanceof String text) {
            try {
                final URI uri = new URI(text.strip());
                final String scheme = uri.getScheme() == null
                    ? ""
                    : uri.getScheme().toLowerCase(Locale.ROOT);
                if ((scheme.equals("http") || scheme.equals("https")) && uri.getHost() != null) {
                    return uri;
                }
            } catch (final URISyntaxException _) {
                // warned below
            }
        }

        warn(key, value == null ? "is missing" : "isn't an absolute http or https url", file);
        return fallback;
    }

    @Nullable
    private static String token(final Map<?, ?> values, @Nullable final String fallback, final Path file) {
        if (!values.containsKey(TOKEN)) {
            warn(TOKEN, "is missing", file);
            return fallback;
        }

        // never log the value, only that its unusable
        final Object value = values.get(TOKEN);
        if (value == null) {
            return null;
        }

        if (!(value instanceof String) && !(value instanceof Number)) {
            warn(TOKEN, "isn't text", file);
            return fallback;
        }

        final String token = value.toString().strip();
        return token.isEmpty() ? null : token;
    }

    private static boolean bool(final Map<?, ?> values, final String key, final boolean fallback, final Path file) {
        final Object value = values.get(key);
        if (value instanceof Boolean flag) {
            return flag;
        }

        warn(key, value == null ? "is missing" : "isn't true or false", file);
        return fallback;
    }

    private static void warn(final String key, final String problem, final Path file) {
        AmethystUtils.LOGGER.warn("The {} in {} {}, using its default", key, file, problem);
    }
}
