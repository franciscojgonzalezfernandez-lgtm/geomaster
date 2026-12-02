package com.geomaster.core.score;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Bootstrap seed from the snapshot key (geo-score REQ-3): the first 8 bytes of
 * sha256(part₁|part₂|…), e.g. project id, window end scan id, formula version and filters. The same
 * inputs always give the same interval.
 */
public final class ScoreSeed {

    private ScoreSeed() {
    }

    public static long of(Object... parts) {
        StringBuilder key = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) {
                key.append('|');
            }
            key.append(parts[i] == null ? "" : parts[i]);
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(key.toString().getBytes(StandardCharsets.UTF_8));
            return ByteBuffer.wrap(digest, 0, Long.BYTES).getLong();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
