package io.github.edxx11.quill.model;

/** Something that sits in a line of text like one character: a picture or a footnote. */
public sealed interface Inline permits Picture, Note {
}
