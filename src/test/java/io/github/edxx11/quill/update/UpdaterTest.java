package io.github.edxx11.quill.update;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class UpdaterTest {

    private static final List<Updater.Asset> RELEASE = List.of(
            asset("EDX-Quill-1.0.9-windows-x64.msi"),
            asset("EDX-Quill-1.0.9-windows-x64-portable.zip"),
            asset("EDX-Quill-1.0.9-mac-apple-silicon.dmg"),
            asset("EDX-Quill-1.0.9-mac-intel.dmg"),
            asset("EDX-Quill-1.0.9-x86_64.AppImage"),
            asset("edx-quill_1.0.9_amd64.deb"),
            asset("EDX-Quill-1.0.9-linux-x86_64.tar.gz"),
            asset("edx-quill-1.0.9.jar"),
            asset("EDX-Quill-1.0.9-aarch64.AppImage"),
            asset("edx-quill_1.0.9_arm64.deb"),
            asset("EDX-Quill-1.0.9-linux-aarch64.tar.gz"),
            asset("SHA256SUMS"));

    private static Updater.Asset asset(String name) {
        return new Updater.Asset(name, "https://github.com/Edx-X11/EDX-Quill/releases/download/v1.0.9/" + name, 10);
    }

    private static String pick(Install.Kind k) {
        return pick(k, "amd64");
    }

    private static String pick(Install.Kind k, String arch) {
        Updater.Asset a = Updater.pick(RELEASE, new Install(k, Path.of("/x"), Path.of("/x")), k.ending(arch));
        return a == null ? null : a.name();
    }

    @Test
    void eachInstallGetsItsOwnDownload() {
        assertEquals("EDX-Quill-1.0.9-windows-x64.msi", pick(Install.Kind.WINDOWS_MSI));
        assertEquals("EDX-Quill-1.0.9-windows-x64-portable.zip", pick(Install.Kind.WINDOWS_PORTABLE));
        assertEquals("EDX-Quill-1.0.9-mac-apple-silicon.dmg", pick(Install.Kind.MAC_APPLE_SILICON));
        assertEquals("EDX-Quill-1.0.9-mac-intel.dmg", pick(Install.Kind.MAC_INTEL));
        assertEquals("EDX-Quill-1.0.9-x86_64.AppImage", pick(Install.Kind.APPIMAGE));
        assertEquals("EDX-Quill-1.0.9-linux-x86_64.tar.gz", pick(Install.Kind.LINUX_FOLDER));
        assertEquals("edx-quill_1.0.9_amd64.deb", pick(Install.Kind.DEB));
        assertEquals("edx-quill-1.0.9.jar", pick(Install.Kind.JAR));
        assertNull(pick(Install.Kind.DEVELOPMENT));
        assertNull(Updater.pick(RELEASE.subList(0, 2), new Install(Install.Kind.MAC_INTEL, Path.of("/x"), null)));
    }

    @Test
    void linuxOnArmNeverGetsAnIntelDownload() {
        assertEquals("EDX-Quill-1.0.9-aarch64.AppImage", pick(Install.Kind.APPIMAGE, "aarch64"));
        assertEquals("EDX-Quill-1.0.9-linux-aarch64.tar.gz", pick(Install.Kind.LINUX_FOLDER, "aarch64"));
        assertEquals("edx-quill_1.0.9_arm64.deb", pick(Install.Kind.DEB, "aarch64"));
        assertEquals("edx-quill-1.0.9.jar", pick(Install.Kind.JAR, "aarch64"));
        assertEquals("EDX-Quill-1.0.9-mac-apple-silicon.dmg", pick(Install.Kind.MAC_APPLE_SILICON, "aarch64"));
        Install ours = new Install(Install.Kind.APPIMAGE, Path.of("/x"), Path.of("/x"));
        assertNull(Updater.pick(RELEASE.subList(0, 8), ours, Install.Kind.APPIMAGE.ending("aarch64")));   // a release without ARM files
    }

    @Test
    void readsChecksums() {
        String sums = "a".repeat(64) + "  EDX-Quill-1.0.9-x86_64.AppImage\n"
                + "B".repeat(64) + " *edx-quill-1.0.9.jar\r\n"
                + "nonsense line\n"
                + "c".repeat(63) + "  short.zip\n";
        assertEquals("a".repeat(64), Updater.sumFor(sums, "EDX-Quill-1.0.9-x86_64.AppImage"));
        assertEquals("b".repeat(64), Updater.sumFor(sums, "edx-quill-1.0.9.jar"));
        assertNull(Updater.sumFor(sums, "short.zip"));
        assertNull(Updater.sumFor(sums, "missing.dmg"));
        assertNull(Updater.sumFor(sums, "EDX-Quill-1.0.9"));
    }

    @Test
    void downloadsOnlyFromGitHub() throws Exception {
        Updater.checkHost("https://github.com/Edx-X11/EDX-Quill/releases/download/v1/x.msi");
        Updater.checkHost("https://objects.githubusercontent.com/github-production-release-asset/x");
        Updater.checkHost("https://release-assets.githubusercontent.com/github-production-release-asset/x");
        for (String bad : List.of("http://github.com/x", "https://evil.example/x", "https://github.com.evil.example/x", "file:///etc/passwd")) {
            assertThrows(java.io.IOException.class, () -> Updater.checkHost(bad), bad);
        }
    }

    @Test
    void refusesReleasesWithoutChecksums() {
        assertThrows(java.io.IOException.class, () -> Updater.download(RELEASE.get(7), null, Files.createTempDirectory("q"), f -> { }));
    }

    @Test
    void hashes() throws Exception {
        Path f = Files.createTempFile("q", ".txt");
        Files.writeString(f, "abc");
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Updater.sha256(f));
    }

    @Test
    void aDevelopmentBuildCantUpdateItself() {
        Install dev = new Install(Install.Kind.DEVELOPMENT, null, null);
        assertFalse(dev.canUpdateItself());
        assertFalse(new Install(Install.Kind.DEB, Path.of("/opt/edx-quill"), null).canUpdateItself());
        assertTrue(dev.whyNot().contains("development"));
    }
}
