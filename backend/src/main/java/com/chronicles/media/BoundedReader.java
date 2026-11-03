package com.chronicles.media;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

public final class BoundedReader {

    private BoundedReader() {}

    public static byte[] readAtMost(InputStream in, long maxBytes) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        long totalRead = 0;
        int n;

        while (true) {
            // Read at most (maxBytes + 1 - totalRead) or buffer.length to never read past maxBytes + 1
            long remainingBeforeOverflow = (maxBytes + 1) - totalRead;
            int toRead = (int) Math.min((long) buffer.length, remainingBeforeOverflow);
            if (toRead <= 0) {
                throw new ImageRejectedException("A imagem deve ter no máximo 5 MB.");
            }

            n = in.read(buffer, 0, toRead);
            if (n == -1) {
                break;
            }

            totalRead += n;
            if (totalRead > maxBytes) {
                throw new ImageRejectedException("A imagem deve ter no máximo 5 MB.");
            }
            baos.write(buffer, 0, n);
        }

        return baos.toByteArray();
    }
}
