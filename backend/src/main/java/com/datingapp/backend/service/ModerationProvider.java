package com.datingapp.backend.service;

import com.datingapp.backend.enums.ModerationStatus;

/**
 * Who screens uploaded photos first (2026-12-21). Exactly one provider is active, chosen by
 * {@code app.moderation.provider}: {@code manual} (the default; every member photo waits for a moderator) or
 * {@code aws} (Amazon Rekognition decides first, only when configured explicitly). ImageModerationService is the
 * one place the rest of the application asks.
 */
public interface ModerationProvider {

    /** The configured name: {@code manual} or {@code aws}. */
    String name();

    /**
     * Whether this provider decides by itself. A manual provider never approves anything: its photos wait for a
     * moderator, and chat photos (which no person reviews) are not screened at all, only reportable.
     */
    boolean automatic();

    /** APPROVED, PENDING (a moderator decides) or REJECTED (refused before anything is stored). */
    ModerationStatus moderate(byte[] imageBytes);
}
