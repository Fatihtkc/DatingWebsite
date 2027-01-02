package com.datingapp.backend.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** V17: why an account was banned. The text is what the member reads when they try to log in. */
@Getter
@RequiredArgsConstructor
public enum BanReason {
    FAKE_PROFILE("Fake profile or pretending to be someone else."),
    HARASSMENT("Harassment or threats."),
    INAPPROPRIATE_CONTENT("Inappropriate photos or messages."),
    SCAM("Fraud or asking for money."),
    SPAM("Spam or advertising."),
    UNDERAGE("Being under 18."),
    OTHER("Breaking the community rules.");

    private final String text;
}
