package io.github.edxx11.quill.model;

/** Something that sits in a line of text like one character: a picture, an equation, a footnote or a line break. */
public sealed interface Inline permits Picture, Note, Break, Formula {
}
