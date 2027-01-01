package io.github.edxx11.quill.io;

import io.github.edxx11.quill.model.Doc;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/** Plain text in and out. Reading recognises UTF-8, UTF-16 (with a byte order mark) and older Windows text. */
public final class TextIO {

    private TextIO() {
    }

    /** Decodes text bytes, working out the encoding. */
    public static String decode(byte[] data) {
        if (data.length >= 3 && (data[0] & 0xFF) == 0xEF && (data[1] & 0xFF) == 0xBB && (data[2] & 0xFF) == 0xBF) {
            return new String(data, 3, data.length - 3, StandardCharsets.UTF_8);
        }
        if (data.length >= 2 && (data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xFE) {
            return new String(data, 2, data.length - 2, StandardCharsets.UTF_16LE);
        }
        if (data.length >= 2 && (data[0] & 0xFF) == 0xFE && (data[1] & 0xFF) == 0xFF) {
            return new String(data, 2, data.length - 2, StandardCharsets.UTF_16BE);
        }
        // UTF-16 without a mark: lots of zero bytes in odd or even places
        if (data.length >= 4 && data.length % 2 == 0) {
            int evenZero = 0;
            int oddZero = 0;
            int sample = Math.min(data.length, 4096);
            for (int i = 0; i < sample; i++) if (data[i] == 0) {
                if (i % 2 == 0) evenZero++;
                else oddZero++;
            }
            if (oddZero > sample / 4 && evenZero == 0) return new String(data, StandardCharsets.UTF_16LE);
            if (evenZero > sample / 4 && oddZero == 0) return new String(data, StandardCharsets.UTF_16BE);
        }
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(data)).toString();
        } catch (CharacterCodingException e) {
            return new String(data, Charset.forName("windows-1252"));
        }
    }

    public static Doc read(byte[] data) {
        return Doc.ofText(decode(data).replace("\0", ""));
    }

    /** UTF-8 text, Windows line endings on Windows so Notepad shows it properly, otherwise \n. */
    public static byte[] write(Doc doc) {
        String text = doc.settled(true).plainText();
        if (text.endsWith("\n")) text = text.substring(0, text.length() - 1);
        // footnotes keep their words: [1] in the text would need a place, so they're listed at the end
        int n = 0;
        StringBuilder notes = new StringBuilder();
        for (var p : doc.paragraphs()) for (var r : p.runs()) {
            if (r.inline() instanceof io.github.edxx11.quill.model.Note note) notes.append("\n[").append(++n).append("] ").append(note.text());
        }
        if (n > 0) text += "\n\nFootnotes" + notes;
        String nl = System.lineSeparator();
        return text.replace("\n", nl).getBytes(StandardCharsets.UTF_8);
    }
}
