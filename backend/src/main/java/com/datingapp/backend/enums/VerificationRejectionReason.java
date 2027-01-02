package com.datingapp.backend.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Why a moderator refused a verification selfie. The text is what the member reads in the notification. */
@Getter
@RequiredArgsConstructor
public enum VerificationRejectionReason {
    WRONG_POSE("The pose wasn't the one we asked for."),
    FACE_NOT_VISIBLE("Your face wasn't clearly visible."),
    DIFFERENT_PERSON("The person didn't look like the one in your photos."),
    NOT_A_LIVE_PHOTO("It looked like a picture of a picture or a screen.");

    private final String text;
}
