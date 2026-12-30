package io.github.edxx11.quill.cloud;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

/** Somewhere backups are kept: a folder a sync app watches, or a cloud account reached directly. */
public interface CloudStore {

    /** A file or folder. {@code id} is whatever the store needs to find it again. */
    record Item(String id, String name, boolean folder, long size, Instant modified) {
    }

    /** A short fixed name for settings, such as "onedrive-folder". */
    String id();

    /** What people see, such as "OneDrive". */
    String label();

    /** What's in {@code folder} ("" for the top); nothing if there's no such folder yet. */
    List<Item> list(String folder) throws IOException;

    /** Saves a file in {@code folder}, making the folder if need be and replacing a file of the same name. */
    void put(String folder, String name, byte[] data) throws IOException;

    byte[] get(Item item) throws IOException;

    void delete(Item item) throws IOException;
}
