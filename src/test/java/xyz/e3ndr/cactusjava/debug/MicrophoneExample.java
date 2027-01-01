package xyz.e3ndr.cactusjava.debug;

import java.util.Scanner;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.TargetDataLine;

import xyz.e3ndr.cactusjava.Cactus;
import xyz.e3ndr.cactusjava.CactusTrickTranscriber;
import xyz.e3ndr.cactusjava.util.ModelLoader;

public class MicrophoneExample {
    private static final AudioFormat FORMAT = new AudioFormat(16000, 16, 1, true, false);
    private static final int BUFFER_SIZE = 16000 * 2/*seconds*/ * 2/*bytes per sample*/;

    public static void main(String[] args) throws Exception {
        ModelLoader.load("whistle.cact");

        final TargetDataLine microphone;
        {
            DataLine.Info microphoneInfo = new DataLine.Info(TargetDataLine.class, FORMAT);
            if (!AudioSystem.isLineSupported(microphoneInfo)) {
                throw new LineUnavailableException("Microphone format not supported");
            }

            microphone = (TargetDataLine) AudioSystem.getLine(microphoneInfo);
        }

        // Set up an asynchronous queue to hold audio chunks. Java's audio system will
        // drop chunks if we don't read them fast enough, so we need to avoid blocking
        // the audio capture thread while we process chunks.
        final LinkedBlockingQueue<float[]> audioQueue = new LinkedBlockingQueue<>();

        final AtomicBoolean running = new AtomicBoolean(true);

        Thread.ofVirtual().name("Microphone Capture Thread").start(() -> {
            try {
                microphone.open(FORMAT);
                microphone.start();

                byte[] buffer = new byte[BUFFER_SIZE];
                while (running.get()) {
                    int bytesRead = microphone.read(buffer, 0, buffer.length);

                    float[] chunk = new float[bytesRead / 2];
                    for (int i = 0; i < bytesRead / 2; i++) {
                        chunk[i] = ((buffer[i * 2 + 1] << 8) | (buffer[i * 2] & 0xFF)) / 32768.0f;
                    }

                    audioQueue.offer(chunk);
                }
            } catch (Exception e) {
                e.printStackTrace();
                System.exit(1);
            }
        });

        Thread.ofVirtual().name("Transcription Thread").start(() -> {
            try (CactusTrickTranscriber session = Cactus.startTrickTranscription(null, null, true)) {
                while (running.get() || !audioQueue.isEmpty()) { // isEmpty check ensures we process all remaining audio after stopping
                    float[] chunk = audioQueue.take();

                    String partial = session.process(chunk, chunk.length);
                    if (partial != null) {
                        System.out.printf("Partial: %s\n", partial);
                    }
                }

                // Finalize the transcription session and print the final result
                System.out.printf("Final: %s\n", session.commit());
                System.exit(0);
            } catch (Exception e) {
                e.printStackTrace();
                System.exit(1);
            }
        });

        try (Scanner scanner = new Scanner(System.in)) {
            System.out.println("Press Enter to stop...");
            scanner.nextLine();
        }
        running.set(false);

        Thread.currentThread().join(); // Keep the main thread alive, the transcription thread will exit the program
    }

}
