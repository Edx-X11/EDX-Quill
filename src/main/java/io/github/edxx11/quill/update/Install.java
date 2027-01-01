package io.github.edxx11.quill.update;

import io.github.edxx11.quill.Main;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * How this copy of EDX Quill was installed, which decides which download replaces it and how.
 *
 * @param kind the kind of install
 * @param root what an update replaces: the install folder, the {@code .app}, the AppImage file or the {@code .jar}
 * @param launcher what to start again afterwards (null for kinds that don't restart themselves)
 */
public record Install(Kind kind, Path root, Path launcher) {

    public enum Kind {
        WINDOWS_MSI("Windows installer", "windows-x64.msi"),
        WINDOWS_PORTABLE("Windows portable", "windows-x64-portable.zip"),
        MAC_APPLE_SILICON("Mac (Apple silicon)", "mac-apple-silicon.dmg"),
        MAC_INTEL("Mac (Intel)", "mac-intel.dmg"),
        APPIMAGE("AppImage", "x86_64.AppImage"),
        LINUX_FOLDER("Linux portable", "linux-x86_64.tar.gz"),
        DEB("Debian package", "_amd64.deb"),
        AUR("Arch (AUR) package", null),
        FLATPAK("Flatpak", null),
        SNAP("Snap", null),
        JAR("Java .jar", ".jar"),
        DEVELOPMENT("development build", null);

        public final String label;
        /** The end of the release file's name that replaces this kind of install, on a PC or Mac. See {@link #ending}. */
        private final String suffix;

        Kind(String label, String suffix) {
            this.label = label;
            this.suffix = suffix;
        }

        /** The end of the release file's name that replaces this kind of install on this computer, or null. */
        public String ending() {
            return ending(System.getProperty("os.arch", ""));
        }

        /** The same for a given processor: Linux has its own downloads for ARM. */
        String ending(String arch) {
            if (!arch.equals("aarch64") && !arch.equals("arm64")) return suffix;
            return switch (this) {
                case APPIMAGE -> "aarch64.AppImage";
                case LINUX_FOLDER -> "linux-aarch64.tar.gz";
                case DEB -> "_arm64.deb";
                default -> suffix;
            };
        }

        public boolean isMac() {
            return this == MAC_APPLE_SILICON || this == MAC_INTEL;
        }
    }

    /** The marker the portable downloads carry next to the jar, so they aren't mistaken for installed copies. */
    public static final String PORTABLE_MARKER = "portable.txt";

    /** Works out how the running EDX Quill was installed. */
    public static Install detect() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        Path jar = ownJar();
        // app stores that update apps themselves: EDX Quill leaves updating to them
        if (os.startsWith("linux") && Files.exists(Path.of("/.flatpak-info"))) return new Install(Kind.FLATPAK, null, null);
        String snap = System.getenv("SNAP");
        if (os.startsWith("linux") && snap != null && !snap.isBlank() && System.getenv("SNAP_NAME") != null) {
            return new Install(Kind.SNAP, Path.of(snap), null);
        }
        String appImage = System.getenv("APPIMAGE");
        if (appImage != null && !appImage.isBlank() && os.startsWith("linux")) {
            Path p = Path.of(appImage).toAbsolutePath();
            return new Install(Kind.APPIMAGE, p, p);
        }
        String appPath = System.getProperty("jpackage.app-path");   // the native launcher, set by jpackage
        if (appPath == null || jar == null) {
            if (jar != null) return new Install(Kind.JAR, jar, jar);
            return new Install(Kind.DEVELOPMENT, null, null);
        }
        Path launcher = Path.of(appPath).toAbsolutePath();
        boolean portable = Files.exists(jar.resolveSibling(PORTABLE_MARKER));
        if (os.startsWith("windows")) {
            // <root>\EDX Quill.exe, and the jar in <root>\app
            return new Install(portable ? Kind.WINDOWS_PORTABLE : Kind.WINDOWS_MSI, launcher.getParent(), launcher);
        }
        if (os.startsWith("mac")) {
            // <root>.app/Contents/MacOS/EDX Quill
            Path app = launcher.getParent().getParent().getParent();
            String arch = System.getProperty("os.arch", "");
            Kind k = arch.contains("aarch64") || arch.contains("arm") ? Kind.MAC_APPLE_SILICON : Kind.MAC_INTEL;
            return new Install(k, app, app);
        }
        // Linux: <root>/bin/edx-quill, and the jar in <root>/lib/app
        Path root = launcher.getParent().getParent();
        if (!portable && root.startsWith(Path.of("/opt"))) {
            // a package manager put it there: pacman for the AUR package, dpkg for the .deb
            return new Install(installedByPacman() ? Kind.AUR : Kind.DEB, root, launcher);
        }
        return new Install(Kind.LINUX_FOLDER, root, launcher);
    }

    private static boolean installedByPacman() {
        try (var dirs = Files.list(Path.of("/var/lib/pacman/local"))) {
            return dirs.anyMatch(d -> d.getFileName().toString().startsWith("edx-quill"));
        } catch (Exception e) {
            return false;
        }
    }

    /** The jar EDX Quill is running from, or null when it runs from classes (a development build). */
    static Path ownJar() {
        try {
            var src = Main.class.getProtectionDomain().getCodeSource();
            if (src == null) return null;
            Path p = Path.of(src.getLocation().toURI()).toAbsolutePath();
            return Files.isRegularFile(p) && p.toString().endsWith(".jar") ? p : null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Whether EDX Quill can replace this install by itself. A .deb needs an administrator, a development build
     * has nothing to replace, and anything in a folder EDX Quill can't write to needs the person to do it.
     */
    public boolean canUpdateItself() {
        if (kind == Kind.DEB || kind == Kind.AUR || kind == Kind.FLATPAK || kind == Kind.SNAP || kind == Kind.DEVELOPMENT || root == null) return false;
        if (kind == Kind.WINDOWS_MSI) return true;   // per-user install: msiexec needs no administrator
        Path parent = root.getParent();
        return parent != null && Files.isWritable(parent) && (Files.isDirectory(root) ? Files.isWritable(root) : Files.isWritable(root));
    }

    /**
     * Whether an app store keeps this copy up to date, so EDX Quill shouldn't even check: only a snap from the
     * Snap Store. A Flatpak or snap installed from the release's file isn't updated by anything else, so EDX Quill
     * still says when there's a new version.
     */
    public boolean storeManaged() {
        return kind == Kind.SNAP && !sideloadedSnap();
    }

    /**
     * A snap installed from a downloaded .snap file (snap install --dangerous) has a revision starting with x,
     * and nothing updates it, so EDX Quill still says when there's a new version.
     */
    static boolean sideloadedSnap() {
        String rev = System.getenv("SNAP_REVISION");
        return rev != null && rev.startsWith("x");
    }

    /** Why it can't, in a sentence, for the update dialog. */
    public String whyNot() {
        return switch (kind) {
            case DEB -> "EDX Quill was installed as a Debian package, which needs your password to update.";
            case AUR -> "EDX Quill was installed from the AUR, so your AUR helper updates it: yay -Syu (or paru -Syu).";
            case FLATPAK -> "EDX Quill was installed as a Flatpak: get the new .flatpak file from the releases page and install it the same way (flatpak install --user).";
            case SNAP -> sideloadedSnap()
                    ? "EDX Quill was installed from a downloaded .snap file: get the new .snap from the releases page and install it the same way."
                    : "EDX Quill was installed from the Snap Store, which keeps it up to date (or run: sudo snap refresh).";
            case DEVELOPMENT -> "This is a development build.";
            default -> "EDX Quill can't write to " + (root == null ? "its folder" : root.getParent()) + ".";
        };
    }
}
