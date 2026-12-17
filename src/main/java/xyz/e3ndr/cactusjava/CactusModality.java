package xyz.e3ndr.cactusjava;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public enum CactusModality {
    TEXT(1),
    SPEECH(2),
    VISION(4);

    /**
     * Native model modality flag value matching {@code CACTUS_TEXT},
     * {@code CACTUS_SPEECH}, and {@code CACTUS_VISION} in {@code cactus.h}.
     */
    public final int id;

}
