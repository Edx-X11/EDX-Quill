package io.github.edxx11.quill.ui;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Opening a file while EDX Quill is running gives it to the one that's running, so it can be a tab there. The running
 * one holds a lock and listens on a socket file, both in the EDX Quill folder, which only this person's programs can
 * use; nothing goes over the network. If any of it doesn't work, EDX Quill starts as usual.
 */
final class Handoff implements AutoCloseable {

    private static final int HELLO = 0x51554C31;
    private static final int MOST = 1000;
    private static final long PATIENCE = 8_000;

    private final FileChannel lockFile;
    private final FileLock lock;
    private final ServerSocketChannel server;
    private final Path socket;

    private Handoff(FileChannel lockFile, FileLock lock, ServerSocketChannel server, Path socket) {
        this.lockFile = lockFile;
        this.lock = lock;
        this.server = server;
        this.socket = socket;
    }

    /** What came of starting: the files were given away, or this one is the one to listen (or neither worked). */
    record Start(boolean given, Handoff listening) {
    }

    /**
     * Gives the files to a running EDX Quill, or becomes the one that's given them. Several started at once (three files
     * picked and opened together) sort it out between them: one gets the lock, and the rest wait for it to listen.
     */
    static Start begin(Path folder, List<Path> files) {
        long until = System.currentTimeMillis() + PATIENCE;
        Path socket = folder.resolve("open.sock");
        try {
            Files.createDirectories(folder);
            while (true) {
                Handoff mine = claim(folder, socket);
                if (mine != null) return new Start(false, mine);
                if (give(socket, files, until - System.currentTimeMillis())) return new Start(true, null);
                if (System.currentTimeMillis() > until) return new Start(false, null);
                Thread.sleep(60);
            }
        } catch (IOException | RuntimeException e) {
            return new Start(false, null);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Start(false, null);
        }
    }

    private static Handoff claim(Path folder, Path socket) throws IOException {
        FileChannel f = FileChannel.open(folder.resolve("open.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        FileLock l = null;
        ServerSocketChannel s = null;
        try {
            try {
                l = f.tryLock();
            } catch (java.nio.channels.OverlappingFileLockException e) {
                // this same program has it
            }
            if (l == null) return null;
            Files.deleteIfExists(socket);   // left by one that crashed
            s = ServerSocketChannel.open(StandardProtocolFamily.UNIX);
            s.bind(UnixDomainSocketAddress.of(socket));
            try {
                Files.setPosixFilePermissions(socket, PosixFilePermissions.fromString("rw-------"));
            } catch (UnsupportedOperationException e) {
                // Windows: the folder is the person's own
            }
            Handoff h = new Handoff(f, l, s, socket);
            f = null;
            s = null;
            return h;
        } finally {
            if (s != null) s.close();
            if (f != null) f.close();   // and its lock with it
        }
    }

    private static boolean give(Path socket, List<Path> files, long patience) {
        try (SocketChannel c = SocketChannel.open(StandardProtocolFamily.UNIX)) {
            // one that hangs mustn't keep this one from starting
            Thread guard = new Thread(() -> {
                try {
                    Thread.sleep(Math.max(1, patience));
                    hangUp(c);
                } catch (InterruptedException | IOException e) {
                    // answered in time
                }
            }, "EDX Quill handing over");
            guard.setDaemon(true);
            guard.start();
            try {
                c.connect(UnixDomainSocketAddress.of(socket));
                DataOutputStream out = new DataOutputStream(Channels.newOutputStream(c));
                out.writeInt(HELLO);
                out.writeInt(files.size());
                for (Path p : files) {
                    byte[] b = p.toAbsolutePath().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    out.writeInt(b.length);
                    out.write(b);
                }
                out.flush();
                return new DataInputStream(Channels.newInputStream(c)).readInt() == HELLO;
            } finally {
                guard.interrupt();
            }
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private static void hangUp(SocketChannel c) throws IOException {
        c.close();
    }

    /** Starts listening. {@code take} is called away from the event thread, and says whether the files were taken. */
    void listen(Predicate<List<Path>> take) {
        Thread t = new Thread(() -> {
            while (server.isOpen()) {
                try (SocketChannel c = server.accept()) {
                    DataInputStream in = new DataInputStream(Channels.newInputStream(c));
                    if (in.readInt() != HELLO) continue;
                    int n = in.readInt();
                    if (n < 0 || n > MOST) continue;
                    List<Path> files = new ArrayList<>();
                    for (int i = 0; i < n; i++) {
                        int len = in.readInt();
                        if (len < 0 || len > 1 << 16) throw new IOException("too long");
                        files.add(Path.of(new String(in.readNBytes(len), java.nio.charset.StandardCharsets.UTF_8)));
                    }
                    if (take.test(files)) new DataOutputStream(Channels.newOutputStream(c)).writeInt(HELLO);
                } catch (IOException | RuntimeException e) {
                    if (!server.isOpen()) return;
                }
            }
        }, "EDX Quill opening files");
        t.setDaemon(true);
        t.start();
    }

    @Override
    public void close() {
        try (lockFile; lock; server) {
            Files.deleteIfExists(socket);
        } catch (IOException e) {
            // it all goes when the program ends
        }
    }
}
