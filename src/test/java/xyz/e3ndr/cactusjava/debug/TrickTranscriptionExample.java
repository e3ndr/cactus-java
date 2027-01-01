package xyz.e3ndr.cactusjava.debug;

import java.io.IOException;

import xyz.e3ndr.cactusjava.Cactus;
import xyz.e3ndr.cactusjava.CactusException;
import xyz.e3ndr.cactusjava.CactusTrickTranscriber;
import xyz.e3ndr.cactusjava.util.ModelLoader;
import xyz.e3ndr.cactusjava.util.WavFixture;

public class TrickTranscriptionExample {

    public static void main(String[] args) throws IOException, CactusException {
        final String fixture = "noisy.f32.wav"; // clean or noisy

        float[] sample = WavFixture.readF32(fixture); // 16khz
        ModelLoader.load("whistle.cact");

        System.out.println("Loaded model, transcribing " + fixture + " (" + sample.length / 16000.0 + "s)");

        try (CactusTrickTranscriber session = Cactus.startTrickTranscription(null, null, true)) {
            float[] buffer = new float[16000 * 1 /*s - the fast pass cadence*/];

            for (int i = 0; i < sample.length; i += buffer.length) {
                int len = Math.min(buffer.length, sample.length - i);
                System.arraycopy(sample, i, buffer, 0, len);

                long start = System.currentTimeMillis();
                String partial = session.process(buffer, len);
                long took = System.currentTimeMillis() - start;

                if (partial != null) {
                    System.out.printf("Partial (%dms): %s\n", took, partial);
                }
            }

            long start = System.currentTimeMillis();
            String fin = session.commit();
            long took = System.currentTimeMillis() - start;

            System.out.printf("Final flush (%dms): %s%n", took, fin);
        }
    }

}
