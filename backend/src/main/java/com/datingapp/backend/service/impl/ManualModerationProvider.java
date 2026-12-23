package com.datingapp.backend.service.impl;

import com.datingapp.backend.enums.ModerationStatus;
import com.datingapp.backend.service.ModerationProvider;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * The default provider: no automatic screening and no network call. Every member and staff photo is stored
 * PENDING and a moderator approves or rejects it (UserImageService). Chat photos are not screened
 * (FileStorageServiceImpl.storeMessageImage); their recipient can report them.
 */
@Component
@ConditionalOnProperty(name = "app.moderation.provider", havingValue = "manual", matchIfMissing = true)
public class ManualModerationProvider implements ModerationProvider {

    @Override
    public String name(){
        return "manual";
    }

    @Override
    public boolean automatic(){
        return false;
    }

    @Override
    public ModerationStatus moderate(byte[] imageBytes){
        return ModerationStatus.PENDING;
    }
}
