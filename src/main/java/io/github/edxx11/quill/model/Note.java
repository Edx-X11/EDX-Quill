package io.github.edxx11.quill.model;

/** A footnote. Its number comes from its place in the document; its text prints at the foot of the page. */
public record Note(String text) implements Inline {
    public Note {
        text = text == null ? "" : text.replace("\r", "").replace('\n', ' ').strip();
    }
}
