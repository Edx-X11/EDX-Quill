package io.github.edxx11.quill.io;

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

class GoogleDocsTest {

    private static final String ID = "1aBcD_EfGhIjKlMnOpQrStUvWxYz-0123456789AB";

    @Test
    void readsDocumentLinks() throws IOException {
        for (String link : new String[]{
                "https://docs.google.com/document/d/" + ID + "/edit?usp=sharing",
                "  https://docs.google.com/document/u/1/d/" + ID + "/view  ",
                "docs.google.com/document/d/" + ID,
                "{\"url\": \"https://docs.google.com/document/d/" + ID + "/edit?usp=docslist_api\", \"doc_id\": \"" + ID + "\"}",
                "{\"doc_id\": \"" + ID + "\", \"resource_id\": \"document:" + ID + "\"}"}) {
            GoogleDocs.Target t = GoogleDocs.parse(link);
            assertTrue(t.document(), link);
            assertEquals(ID, t.id(), link);
            assertEquals("https://docs.google.com/document/d/" + ID + "/export?format=docx", t.download().toString());
        }
    }

    @Test
    void readsDriveFileLinks() throws IOException {
        for (String link : new String[]{"https://drive.google.com/file/d/" + ID + "/view?usp=drive_link",
                "https://drive.google.com/open?id=" + ID, "https://drive.google.com/uc?export=download&id=" + ID}) {
            GoogleDocs.Target t = GoogleDocs.parse(link);
            assertFalse(t.document(), link);
            assertEquals(ID, t.id(), link);
        }
    }

    @Test
    void explainsWhatItCantOpen() {
        assertTrue(assertThrows(IOException.class, () -> GoogleDocs.parse("https://docs.google.com/spreadsheets/d/" + ID + "/edit"))
                .getMessage().contains("not Sheets"));
        assertTrue(assertThrows(IOException.class, () -> GoogleDocs.parse("https://docs.google.com/document/d/e/2PACX-" + ID + "/pub"))
                .getMessage().contains("Publish to the web"));
        assertThrows(IOException.class, () -> GoogleDocs.parse("https://example.com/document/d/" + ID));
        assertThrows(IOException.class, () -> GoogleDocs.parse("{\"doc_id\": \"" + ID + "\", \"resource_id\": \"spreadsheet:" + ID + "\"}"));
        assertThrows(IOException.class, () -> GoogleDocs.parse("{not json"));
    }

    @Test
    void namesFromDownloads() {
        assertEquals("Trip notes.docx", GoogleDocs.fileName("attachment; filename=\"Trip notes.docx\"; filename*=UTF-8''Trip%20notes.docx"));
        assertEquals("Café plan.docx", GoogleDocs.fileName("attachment; filename*=UTF-8''Caf%C3%A9%20plan.docx"));
        assertEquals("a_b.docx", GoogleDocs.fileName("attachment; filename=\"a/b.docx\""));
        assertNull(GoogleDocs.fileName(""));
        assertTrue(GoogleDocs.looksLike("https://docs.google.com/document/d/x"));
        assertFalse(GoogleDocs.looksLike("notes.docx"));
    }
}
