package io.github.justedlev.spawnkeeper.mods.local;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;
import java.util.jar.Attributes;
import java.util.jar.Manifest;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Reads small files from archives that may be damaged or made to exhaust the memory.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class Archives {

    /**
     * Much larger than any real metadata file.
     */
    static final int MAX_FILE_SIZE = 1024 * 1024;

    /**
     * Returns the content, or nothing if the archive has no such file.
     */
    static Optional<byte[]> read(ZipFile archive, String name) throws IOException {
        ZipEntry entry = archive.getEntry(name);
        if (entry == null || entry.isDirectory()) {
            return Optional.empty();
        }
        try (InputStream input = archive.getInputStream(entry)) {
            return Optional.of(read(input));
        }
    }

    /**
     * The size in the archive can be wrong, so this counts what is really read.
     */
    static byte[] read(InputStream input) throws IOException {
        byte[] content = input.readNBytes(MAX_FILE_SIZE + 1);
        if (content.length > MAX_FILE_SIZE) {
            throw new TooLargeException();
        }
        return content;
    }

    /**
     * Returns an empty string if there is no usable manifest, or no such attribute.
     */
    static String manifestValue(ZipFile archive, Attributes.Name name) throws IOException {
        try {
            Optional<byte[]> content = read(archive, "META-INF/MANIFEST.MF");
            Manifest manifest = new Manifest(new ByteArrayInputStream(content.orElse(new byte[0])));
            return Optional.ofNullable(manifest.getMainAttributes().getValue(name)).map(String::trim).orElse("");
        } catch (TooLargeException | IllegalArgumentException e) {
            return "";
        }
    }

    static final class TooLargeException extends IOException {

        TooLargeException() {
            super("Too much data in the archive");
        }
    }

    /**
     * Stops with an error when more than the allowed amount has been read.
     */
    static final class LimitedStream extends FilterInputStream {

        private final Budget budget;

        LimitedStream(InputStream input, Budget budget) {
            super(input);
            this.budget = budget;
        }

        @Override
        public int read() throws IOException {
            int value = super.read();
            budget.use(value < 0 ? 0 : 1);
            return value;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            int count = super.read(buffer, offset, length);
            budget.use(Math.max(count, 0));
            return count;
        }

        @Override
        public boolean markSupported() {
            return false;
        }
    }

    /**
     * The amount of data that may still be unpacked from one file.
     */
    static final class Budget {

        private long remaining;

        Budget(long bytes) {
            remaining = bytes;
        }

        void use(long bytes) throws TooLargeException {
            remaining -= bytes;
            if (remaining < 0) {
                throw new TooLargeException();
            }
        }
    }
}
