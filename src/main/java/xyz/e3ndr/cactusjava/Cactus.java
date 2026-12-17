package xyz.e3ndr.cactusjava;

import lombok.NonNull;

@SuppressWarnings("deprecation")
public class Cactus {

    public static void loadModel(@NonNull byte[] cact) throws CactusException {
        CactusEngine.cactusLoad(cact);
    }

    public static boolean isLoaded(@NonNull CactusModality modality) {
        int bitmask = CactusEngine.cactusModels();
        return (bitmask & modality.id) != 0;
    }

}
