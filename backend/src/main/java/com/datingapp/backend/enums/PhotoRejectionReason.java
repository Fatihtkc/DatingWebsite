package com.datingapp.backend.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** V17: why a moderator rejected a photo. The text is what its owner reads in the notification. */
@Getter
@RequiredArgsConstructor
public enum PhotoRejectionReason {
    NO_CLEAR_FACE("Your face isn't clearly visible."),
    SOMEONE_ELSE("The photo seems to show someone else."),
    NUDITY("It shows nudity or sexual content."),
    VIOLENCE("It shows violence, weapons or hateful content."),
    MINOR_IN_PHOTO("It shows a child."),
    CONTACT_DETAILS("It contains contact details, links or advertising."),
    LOW_QUALITY("It is too blurry, dark or small."),
    OTHER("It doesn't follow our photo rules.");

    private final String text;
}
