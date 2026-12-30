package io.github.edxx11.quill.model;

/** A remark attached to a stretch of text. It shows in the editor and in Word, and never prints. */
public record Comment(String author, String text) {
    public Comment {
        author = author == null ? "" : author.strip();
        text = text == null ? "" : text.replace("\r", "").strip();
    }
}
