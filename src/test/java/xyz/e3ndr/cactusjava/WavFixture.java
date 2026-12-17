package xyz.e3ndr.cactusjava;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Loads 16 kHz mono float32 WAV fixtures from the test classpath
 * ({@code /models/<name>}).
 */
final class WavFixture {

    private WavFixture() {
    }

    static float[] readF32(String name) throws IOException {
        try (InputStream in = WavFixture.class.getResourceAsStream("/models/" + name)) {
            if (in == null) {
                throw new IOException("Test fixture not found on classpath: /models/" + name);
            }
            byte[] raw = in.readAllBytes();
            int pos = 12;
            while (pos + 8 <= raw.length) {
                String id = new String(raw, pos, 4);
                int size = ByteBuffer.wrap(raw, pos + 4, 4).order(ByteOrder.LITTLE_ENDIAN).getInt();
                pos += 8;
                if (id.equals("data")) {
                    ByteBuffer bb = ByteBuffer.wrap(raw, pos, size).order(ByteOrder.LITTLE_ENDIAN);
                    float[] samples = new float[size / 4];
                    for (int i = 0; i < samples.length; i++) {
                        samples[i] = bb.getFloat();
                    }
                    return samples;
                }
                pos += size + (size & 1);
            }
            throw new IOException("No data chunk in WAV fixture: /models/" + name);
        }
    }

}
