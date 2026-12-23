package com.datingapp.backend.service;

import com.datingapp.backend.enums.ModerationStatus;

/** Screens uploaded photos through the active ModerationProvider (manual by default, AWS Rekognition when configured). */
public interface ImageModerationService {

    ModerationStatus moderate(byte[] imageBytes);

    /** False for the manual provider: nothing is approved automatically, and chat photos are not screened. */
    boolean isAutomatic();

    /** {@code manual} or {@code aws}. */
    String providerName();
}
