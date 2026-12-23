package com.datingapp.backend.service.impl;

import com.datingapp.backend.enums.ModerationStatus;
import com.datingapp.backend.service.ImageModerationService;
import com.datingapp.backend.service.ModerationProvider;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * The moderation service the rest of the application uses (FileStorageServiceImpl). Since 2026-12-21 it delegates
 * to the one active ModerationProvider, chosen by {@code app.moderation.provider} ({@code manual} by default,
 * {@code aws} only when configured). The Rekognition code moved unchanged to AwsRekognitionProvider.
 */
@Service
public class ImageModerationServiceImpl implements ImageModerationService {

    private static final Logger log = LoggerFactory.getLogger(ImageModerationServiceImpl.class);

    private final ModerationProvider provider;

    public ImageModerationServiceImpl(ObjectProvider<ModerationProvider> providers,
                                      @Value("${app.moderation.provider:manual}") String configured){
        List<ModerationProvider> active = providers.orderedStream().toList();
        if (active.size() != 1){
            // An unknown value leaves no provider: stop at startup instead of storing photos unscreened.
            throw new IllegalStateException("app.moderation.provider must be 'manual' or 'aws' (is '" + configured + "').");
        }
        this.provider = active.get(0);
        log.info("Photo moderation provider: {}", provider.name());
    }

    @Override
    public ModerationStatus moderate(byte[] imageBytes){
        return provider.moderate(imageBytes);
    }

    @Override
    public boolean isAutomatic(){
        return provider.automatic();
    }

    @Override
    public String providerName(){
        return provider.name();
    }
}
