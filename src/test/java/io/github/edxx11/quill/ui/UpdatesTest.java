package io.github.edxx11.quill.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UpdatesTest {

    @Test
    void versionsCompareAsNumbers() {
        assertTrue(Updates.compare("v1.0.12", "1.0.9") > 0);
        assertTrue(Updates.compare("1.0.9", "1.0.12") < 0);
        assertEquals(0, Updates.compare("v1.0", "1.0.0"));
        assertTrue(Updates.compare("1.1.0", "1.0.99") > 0);
        assertTrue(Updates.compare("2.0", "1.9.9") > 0);
    }

    @Test
    void onlyNewerFinishedReleasesCount() {
        String rel = "{\"tag_name\":\"v1.0.7\",\"html_url\":\"https://github.com/Edx-X11/EDX-Quill/releases/tag/v1.0.7\",\"assets\":[{\"name\":\"a\"}]}";
        assertEquals("1.0.7", Updates.newer(rel, "1.0.3").orElseThrow().version());
        assertTrue(Updates.newer(rel, "1.0.7").isEmpty());
        assertTrue(Updates.newer(rel, "1.0.8").isEmpty());
        assertTrue(Updates.newer(rel.replace("\"tag_name\"", "\"prerelease\":true,\"tag_name\""), "1.0.0").isEmpty());
        assertTrue(Updates.newer(rel.replace("[{\"name\":\"a\"}]", "[]"), "1.0.0").isEmpty());
        assertTrue(Updates.newer("[]", "1.0.0").isEmpty());
    }

    @Test
    void readsTheDownloads() {
        String rel = "{\"tag_name\":\"v1.0.9\",\"html_url\":\"https://github.com/x\",\"body\":\"notes\",\"assets\":["
                + "{\"name\":\"SHA256SUMS\",\"size\":900,\"browser_download_url\":\"https://github.com/s\"},"
                + "{\"name\":\"edx-quill-1.0.9.jar\",\"size\":12,\"browser_download_url\":\"https://github.com/j\"},"
                + "{\"name\":\"no url\"}]}";
        Updates.Release r = Updates.newer(rel, "1.0.1").orElseThrow();
        assertEquals(2, r.assets().size());
        assertEquals("https://github.com/s", r.sums().url());
        assertEquals(12, r.assets().get(1).size());
        assertEquals("notes", r.notes());
    }

    @Test
    void modes() {
        assertEquals(Updates.Mode.AUTO, Updates.Mode.parse("auto"));
        assertEquals(Updates.Mode.ASK, Updates.Mode.parse("nonsense"));
        assertEquals(Updates.Mode.ASK, Updates.Mode.parse(null));
    }
}
