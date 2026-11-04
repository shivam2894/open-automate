package com.openautomate.util;

import com.openautomate.exception.PayloadTooLargeException;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * An InputStream wrapper that bounds the total number of bytes read,
 * throwing PayloadTooLargeException if the limit is exceeded.
 */
public class BoundedInputStream extends FilterInputStream {

    private final long maxBytes;
    private long count = 0;

    public BoundedInputStream(InputStream in, long maxBytes) {
        super(in);
        this.maxBytes = maxBytes;
    }

    @Override
    public int read() throws IOException {
        int b = super.read();
        if (b != -1) {
            count++;
            checkLimit();
        }
        return b;
    }

    @Override
    public int read(byte[] b, int off, int len) throws IOException {
        int n = super.read(b, off, len);
        if (n != -1) {
            count += n;
            checkLimit();
        }
        return n;
    }

    private void checkLimit() {
        if (count > maxBytes) {
            throw new PayloadTooLargeException("Upload stream exceeded maximum permitted size of " + maxBytes + " bytes");
        }
    }

    public long getCount() {
        return count;
    }
}

