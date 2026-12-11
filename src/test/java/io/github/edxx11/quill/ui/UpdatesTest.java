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
        assertTrue(Updates.newer(rel.replace("[{\"name\":\"a\"}]", "[]"), "1.0.0").isEmpty(), "a release still uploading its files");
        assertTrue(Updates.newer("[]", "1.0.0").isEmpty());
    }
}
