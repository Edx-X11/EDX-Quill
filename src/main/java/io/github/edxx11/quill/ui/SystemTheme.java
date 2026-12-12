package io.github.edxx11.quill.ui;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Whether the computer is set to a light or a dark look, so "Match the system" can pick Rose Dawn or E_DX Rose.
 * Windows: the apps light-mode setting. macOS: the appearance. Linux: GNOME's colour scheme, then KDE's.
 * Anything it can't read counts as dark, the theme EDX Quill always had.
 */
final class SystemTheme {

    private static Boolean cached;

    private SystemTheme() {
    }

    static synchronized boolean prefersLight() {
        if (cached == null) cached = detect();
        return cached;
    }

    private static boolean detect() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        try {
            if (os.startsWith("windows")) {
                String out = run("reg", "query", "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize", "/v", "AppsUseLightTheme");
                return out != null && out.matches("(?s).*AppsUseLightTheme\\s+REG_DWORD\\s+0x0*1\\b.*");
            }
            if (os.startsWith("mac")) {
                // prints "Dark" in dark mode; in light mode the key doesn't exist and the command fails
                String out = run("defaults", "read", "-g", "AppleInterfaceStyle");
                return out == null || !out.trim().equalsIgnoreCase("Dark");
            }
            String gnome = run("gsettings", "get", "org.gnome.desktop.interface", "color-scheme");
            if (gnome != null && gnome.contains("prefer-light")) return true;
            if (gnome != null && gnome.contains("prefer-dark")) return false;
            Path kde = Path.of(System.getProperty("user.home"), ".config", "kdeglobals");
            if (Files.isRegularFile(kde)) {
                for (String line : Files.readAllLines(kde, StandardCharsets.UTF_8)) {
                    if (line.startsWith("ColorScheme=")) {
                        String scheme = line.substring(12).toLowerCase(Locale.ROOT);
                        return scheme.contains("light") || scheme.contains("dawn") || scheme.equals("breeze") || scheme.equals("breezeclassic");
                    }
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // can't tell: dark
        }
        return false;
    }

    /** The command's output, or null if it couldn't run, failed or took more than two seconds. */
    private static String run(String... cmd) {
        try {
            Process p = new ProcessBuilder(List.of(cmd)).redirectErrorStream(true).start();
            if (!p.waitFor(2, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return null;
            }
            String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            return p.exitValue() == 0 ? out : null;
        } catch (IOException e) {
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
    }
}
