package com.ciudify.experiments.localindex;

import java.io.Closeable;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** Read-only positional access. Tests wrap it to inject failures at an exact offset. */
public interface ByteSource extends Closeable {
    /** Same contract as {@link FileChannel#read(ByteBuffer, long)}: may be short, -1 at the end. */
    int read(ByteBuffer target, long position) throws IOException;

    long size() throws IOException;

    /** Opens a source; the default is {@link #file(Path)}. */
    @FunctionalInterface
    interface Opener {
        ByteSource open(Path path) throws IOException;
    }

    static ByteSource file(Path path) throws IOException {
        FileChannel channel = FileChannel.open(path, StandardOpenOption.READ);
        return new ByteSource() {
            @Override
            public int read(ByteBuffer target, long position) throws IOException {
                return channel.read(target, position);
            }

            @Override
            public long size() throws IOException {
                return channel.size();
            }

            @Override
            public void close() throws IOException {
                channel.close();
            }
        };
    }

    /** Fills the buffer unless the source ends first; returns the bytes transferred. */
    static int readFully(ByteSource source, ByteBuffer target, long position) throws IOException {
        int total = 0;
        while (target.hasRemaining()) {
            int read = source.read(target, position + total);
            if (read < 0) {
                break;
            }
            total += read;
        }
        return total;
    }
}
