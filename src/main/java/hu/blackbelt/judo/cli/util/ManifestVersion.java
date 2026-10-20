package hu.blackbelt.judo.cli.util;

import picocli.CommandLine.IVersionProvider;

/**
 * Reads the CLI version from the jar manifest ({@code Implementation-Version}) instead of a
 * hard-coded string (field report issue 12). Falls back to "development" when run from classes.
 */
public final class ManifestVersion implements IVersionProvider {

    public static String get() {
        String v = ManifestVersion.class.getPackage().getImplementationVersion();
        return v != null && !v.isBlank() ? v : "development";
    }

    /**
     * Identity of the running jar: manifest version + jar size + mtime. A daemon whose
     * identity differs from the client's was started from another build (field report 12).
     */
    public static String jarIdentity() {
        try {
            var src = ManifestVersion.class.getProtectionDomain().getCodeSource();
            java.nio.file.Path jar = java.nio.file.Path.of(src.getLocation().toURI());
            if (java.nio.file.Files.isRegularFile(jar)) {
                return get() + "@" + java.nio.file.Files.size(jar) + ":"
                    + java.nio.file.Files.getLastModifiedTime(jar).toMillis();
            }
        } catch (Exception ignored) {
            // classes directory or unknown location: version only
        }
        return get();
    }

    @Override
    public String[] getVersion() {
        return new String[] { "judo-model-cli " + get() };
    }
}
