package xyz.e3ndr.cactusjava.test;

import java.io.IOException;

import xyz.e3ndr.cactusjava.Cactus;
import xyz.e3ndr.cactusjava.CactusException;

public class ModelLoader {

    public static void load(String name) throws IOException, CactusException {
        byte[] bytes = ModelLoader.class.getResourceAsStream("/models/" + name).readAllBytes();
        Cactus.loadModel(bytes);
    }

}
