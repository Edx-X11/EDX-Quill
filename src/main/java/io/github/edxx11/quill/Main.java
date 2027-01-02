package io.github.edxx11.quill;

import io.github.edxx11.quill.io.Formats;
import io.github.edxx11.quill.io.QuillJson;
import io.github.edxx11.quill.model.Doc;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Starts EDX Quill. With no arguments, or with files, opens the editor. A few command-line jobs work without a
 * window: converting between formats and printing a document's text or structure.
 */
public final class Main {

    public static final String NAME = "EDX Quill";
    public static final String VERSION = Optional.ofNullable(Main.class.getPackage().getImplementationVersion()).orElse("dev");

    private Main() {
    }

    public static void main(String[] args) {
        int code = cli(List.of(args), System.out, System.err);
        if (code >= 0) {
            System.exit(code);
            return;
        }
        List<Path> files = new ArrayList<>();
        for (String a : args) if (!a.startsWith("--")) files.add(Path.of(a));
        io.github.edxx11.quill.ui.QuillApp.launch(files);
    }

    /** Runs a command-line job and returns its exit code, or -1 if the editor should open instead. */
    static int cli(List<String> args, PrintStream out, PrintStream err) {
        if (args.isEmpty()) return -1;
        try {
            switch (args.getFirst()) {
                case "--version", "-v" -> {
                    out.println(NAME + " " + VERSION);
                    return 0;
                }
                case "--help", "-h" -> {
                    out.println("""
                            %s %s, a document editor by EDX.

                              edx-quill [FILE...]                open the editor (with these files)
                              edx-quill --convert IN OUT         convert IN to OUT; the type comes from OUT's name:
                                                                 .docx, .odt, .pdf, .html, .md, .txt, .json, .zip,
                                                                 .tar.gz or .rbicrate. IN can be a Google Docs link
                              edx-quill --text FILE              print a document's text
                              edx-quill --json FILE              print a document as EDX Quill JSON
                              edx-quill --version

                            Opens .docx, .odt, .doc (Word 97–2003, and RTF saved as .doc), .rtf, .html, .md, .txt, .json,
                            .rbicrate, its own .zip archives, and Google Docs (.gdoc files and shared links).
                            """.formatted(NAME, VERSION));
                    return 0;
                }
                case "--convert" -> {
                    if (args.size() != 3) {
                        err.println("Usage: edx-quill --convert IN OUT");
                        return 2;
                    }
                    Path to = Path.of(args.get(2));
                    Doc doc;
                    if (io.github.edxx11.quill.io.GoogleDocs.looksLike(args.get(1)) && !Files.exists(Path.of(args.get(1)))) {
                        // a Google Docs link, shared with "Anyone with the link"
                        doc = io.github.edxx11.quill.io.GoogleDocs.fetch(args.get(1)).doc();
                    } else {
                        Path in = Path.of(args.get(1));
                        if (Files.exists(to) && Files.isSameFile(in, to)) {
                            err.println("IN and OUT are the same file.");
                            return 2;
                        }
                        Formats.Opened o = Formats.open(in);
                        if (o.repaired()) err.println("This file is damaged: some of it may be missing or out of place.");
                        doc = o.doc();
                    }
                    Formats.Kind kind = Formats.Kind.byName(to.getFileName().toString());
                    Formats.save(doc, to, kind);
                    out.println("Saved " + to + " (" + kind.label + ", " + doc.wordCount() + " words)");
                    return 0;
                }
                case "--text", "--json" -> {
                    if (args.size() != 2) {
                        err.println("Usage: edx-quill " + args.getFirst() + " FILE");
                        return 2;
                    }
                    Doc doc = Formats.open(Path.of(args.get(1))).doc();
                    out.print(args.getFirst().equals("--text") ? doc.plainText() : QuillJson.write(doc));
                    return 0;
                }
                case "--check-updates" -> {
                    // asks GitHub for the newest release with this Java, and says what came back (used by the build
                    // checks: a Java missing its web or TLS parts fails here instead of in people's hands)
                    try {
                        var r = io.github.edxx11.quill.ui.Updates.fetchLatest().get(30, java.util.concurrent.TimeUnit.SECONDS);
                        out.println("GitHub answered " + r.statusCode());
                        var newer = r.statusCode() == 200 ? io.github.edxx11.quill.ui.Updates.newer(r.body(), "0") : java.util.Optional.<io.github.edxx11.quill.ui.Updates.Release>empty();
                        newer.ifPresent(rel -> out.println("newest release: " + rel.version() + " with " + rel.assets().size() + " downloads"));
                        return 0;
                    } catch (Exception e) {
                        Throwable c = e instanceof java.util.concurrent.ExecutionException && e.getCause() != null ? e.getCause() : e;
                        err.println("Couldn't reach GitHub: " + c);
                        return 1;
                    }
                }
                case "--update-info" -> {
                    // how this copy was installed, and what an update would replace (used by the release checks)
                    io.github.edxx11.quill.update.Install in = io.github.edxx11.quill.update.Install.detect();
                    out.println("kind: " + in.kind());
                    out.println("root: " + in.root());
                    out.println("launcher: " + in.launcher());
                    out.println("download: *" + in.kind().ending());
                    out.println("updates itself: " + (in.canUpdateItself() ? "yes" : "no (" + in.whyNot() + ")"));
                    return 0;
                }
                case "--install-update" -> {
                    // installs a downloaded package over this copy once this process ends, as the app does on close
                    if (args.size() < 2) {
                        err.println("Usage: edx-quill --install-update PACKAGE [--restart]");
                        return 2;
                    }
                    io.github.edxx11.quill.update.Install in = io.github.edxx11.quill.update.Install.detect();
                    if (!in.canUpdateItself()) {
                        err.println("Can't update this copy by itself: " + in.whyNot());
                        return 1;
                    }
                    Path dir = io.github.edxx11.quill.update.Updater.folder(io.github.edxx11.quill.ui.Settings.folder());
                    Files.createDirectories(dir);
                    Path pkg = Path.of(args.get(1)).toAbsolutePath();
                    Path copy = dir.resolve(pkg.getFileName());
                    if (!Files.isSameFile(pkg.getParent(), dir)) Files.copy(pkg, copy, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    Path log = io.github.edxx11.quill.update.Updater.startInstaller(new io.github.edxx11.quill.update.Updater.Ready("(local)", copy, in),
                            ProcessHandle.current().pid(), args.contains("--restart"), dir);
                    out.println("Installing " + pkg.getFileName() + " over " + in.root() + " once this process ends.");
                    out.println("log: " + log);
                    return 0;
                }
                default -> {
                    if (args.getFirst().startsWith("--")) {
                        err.println("Unknown option " + args.getFirst() + ". Try --help.");
                        return 2;
                    }
                    return -1;
                }
            }
        } catch (InterruptedException e) {
            err.println("Stopped.");
            return 1;
        } catch (IOException | RuntimeException e) {
            err.println("Couldn't do that: " + (e.getMessage() == null ? e.toString() : e.getMessage()));
            return 1;
        }
    }
}
