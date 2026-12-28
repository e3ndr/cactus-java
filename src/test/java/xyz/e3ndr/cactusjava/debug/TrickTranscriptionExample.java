package xyz.e3ndr.cactusjava.debug;

import java.io.IOException;

import xyz.e3ndr.cactusjava.Cactus;
import xyz.e3ndr.cactusjava.CactusException;
import xyz.e3ndr.cactusjava.CactusTrickTranscriber;
import xyz.e3ndr.cactusjava.types.transcription.CactusTranscription;
import xyz.e3ndr.cactusjava.util.ModelLoader;
import xyz.e3ndr.cactusjava.util.WavFixture;

public class TrickTranscriptionExample {

    public static void main(String[] args) throws IOException, CactusException {
        final String fixture = "noisy.f32.wav"; // clean or noisy

        float[] sample = WavFixture.readF32(fixture); // 16khz
        ModelLoader.load("whistle.cact");

        System.out.println("Loaded model, transcribing " + fixture + " (" + sample.length / 16000.0 + "s)");

        try (CactusTrickTranscriber session = Cactus.startTrickTranscription(null, null, false)) {
            float[] buffer = new float[16000 * 2 /*s*/];

            for (int i = 0; i < sample.length; i += buffer.length) {
                int len = Math.min(buffer.length, sample.length - i);
                System.arraycopy(sample, i, buffer, 0, len);

                long start = System.currentTimeMillis();
                String partial = session.process(buffer, len);

                long took = System.currentTimeMillis() - start;
                double rate = (len / 16000.0 * 1000.0) / took;

                if (partial == null) {
                    System.out.printf("Partial (%dms): <null>\n", took); // Rate would be infinite here, so don't print it.
                } else {
                    System.out.printf("Partial (%dms, %.2fx): %s\n", took, rate, partial);
                }
            }

            long start = System.currentTimeMillis();
            CactusTranscription fin = session.stop();

            long took = System.currentTimeMillis() - start;
            double rate = (sample.length / 16000.0 * 1000.0) / took;

            System.out.printf("Final (%dms, %.2fx): %s\n", took, rate, fin);
        }
    }

}
