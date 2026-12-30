package android.print;

import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.util.function.Consumer;

/**
 * Prints to a PDF file without the print screen. It's in this package because Android only lets classes here answer a
 * print adapter.
 */
public final class PdfFile {
    private PdfFile() {
    }

    /** Tells `done` null when the file is written, or what went wrong. */
    public static void write(PrintDocumentAdapter a, PrintAttributes how, File to, Consumer<String> done) {
        a.onStart();
        a.onLayout(null, how, new CancellationSignal(), new PrintDocumentAdapter.LayoutResultCallback() {
            @Override
            public void onLayoutFinished(PrintDocumentInfo info, boolean changed) {
                try {
                    ParcelFileDescriptor f = ParcelFileDescriptor.open(to, ParcelFileDescriptor.MODE_CREATE | ParcelFileDescriptor.MODE_TRUNCATE | ParcelFileDescriptor.MODE_READ_WRITE);
                    a.onWrite(new PageRange[]{PageRange.ALL_PAGES}, f, new CancellationSignal(), new PrintDocumentAdapter.WriteResultCallback() {
                        @Override
                        public void onWriteFinished(PageRange[] pages) {
                            end(null);
                        }

                        @Override
                        public void onWriteFailed(CharSequence why) {
                            end(String.valueOf(why));
                        }

                        private void end(String why) {
                            try {
                                f.close();
                            } catch (java.io.IOException e) {
                                // it's written, or it isn't
                            }
                            a.onFinish();
                            done.accept(why);
                        }
                    });
                } catch (java.io.IOException | RuntimeException e) {
                    done.accept(String.valueOf(e.getMessage()));
                }
            }

            @Override
            public void onLayoutFailed(CharSequence why) {
                a.onFinish();
                done.accept(String.valueOf(why));
            }
        }, null);
    }
}
