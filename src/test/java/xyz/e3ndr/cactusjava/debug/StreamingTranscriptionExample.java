package xyz.e3ndr.cactusjava.debug;

import java.io.IOException;

import xyz.e3ndr.cactusjava.Cactus;
import xyz.e3ndr.cactusjava.CactusException;
import xyz.e3ndr.cactusjava.CactusTranscriber;
import xyz.e3ndr.cactusjava.util.ModelLoader;
import xyz.e3ndr.cactusjava.util.WavFixture;

public class StreamingTranscriptionExample {

    // See the deprecation comment in Cactus.startStreamingTranscription() for
    // reasons why you shouldn't use this version of the API, see
    // TrickTranscriptionExample.java for the recommended way to do streaming
    // transcription.
    @SuppressWarnings("deprecation")
    public static void main(String[] args) throws IOException, CactusException {
        final String fixture = "noisy.f32.wav"; // clean or noisy

        float[] sample = WavFixture.readF32(fixture); // 16khz
        ModelLoader.load("whistle.cact");

        System.out.println("Loaded model, transcribing " + fixture + " (" + sample.length / 16000.0 + "s)");

        try (CactusTranscriber session = Cactus.startStreamingTranscription(null, null)) {
            float[] buffer = new float[16000 * 2/*s*/];

            for (int i = 0; i < sample.length; i += buffer.length) {
                int len = Math.min(buffer.length, sample.length - i);
                System.arraycopy(sample, i, buffer, 0, len);

                System.out.println(session.process(buffer, len));
            }

            System.out.println(session.stop());
        }
    }

}
