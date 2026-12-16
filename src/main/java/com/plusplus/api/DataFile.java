package com.plusplus.api;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.CompletableFuture;

public interface DataFile {

    String name();

    InputStream read() throws IOException;

    CompletableFuture<Void> write(Body body);

    CompletableFuture<Void> append(byte[] data);

    CompletableFuture<Void> delete();

    interface Body {

        void writeTo(OutputStream out) throws IOException;
    }
}
