package xyz.e3ndr.cactusjava.test;

import java.io.IOException;
import java.io.InputStream;

import xyz.e3ndr.cactusjava.Cactus;
import xyz.e3ndr.cactusjava.CactusException;

/**
 * Test helper for loading the bundled {@code .cact} models from the test
 * classpath ({@code /models/<name>}).
 */
public final class ModelLoader {

    private ModelLoader() {
    }

    /**
     * @param  name            model file name (e.g. {@code whistle.cact})
     * 
     * @return                 the raw {@code .cact} bundle bytes
     * 
     * @throws IOException     if the resource is missing or unreadable
     */
    public static byte[] readBytes(String name) throws IOException {
        try (InputStream in = ModelLoader.class.getResourceAsStream("/models/" + name)) {
            if (in == null) {
                throw new IOException("Test model not found on classpath: /models/" + name);
            }
            return in.readAllBytes();
        }
    }

    /**
     * Loads a bundled model into the native runtime.
     *
     * @param  name            model file name (e.g. {@code whistle.cact})
     * 
     * @throws IOException     if the resource is missing or unreadable
     * @throws CactusException if the native load fails
     */
    public static void load(String name) throws IOException, CactusException {
        Cactus.loadModel(readBytes(name));
    }

}
