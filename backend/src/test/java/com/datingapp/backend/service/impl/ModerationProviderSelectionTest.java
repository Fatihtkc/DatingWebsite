package com.datingapp.backend.service.impl;

import com.datingapp.backend.enums.ModerationStatus;
import com.datingapp.backend.service.ImageModerationService;
import com.datingapp.backend.service.ModerationProvider;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 2026-12-21: which photo moderation provider is active. Manual unless {@code app.moderation.provider=aws} is set
 * explicitly; an unknown value stops the start. No AWS call is made: building the Rekognition client contacts
 * nothing, and no photo is moderated in the AWS case here.
 */
class ModerationProviderSelectionTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
        .withUserConfiguration(ManualModerationProvider.class, AwsRekognitionProvider.class, ImageModerationServiceImpl.class)
        .withPropertyValues("aws.rekognition.region=eu-central-1");

    @Test
    void withoutAnySettingTheManualProviderIsActiveAndNoRekognitionClientExists(){
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(ModerationProvider.class);
            assertThat(context).hasSingleBean(ManualModerationProvider.class);
            assertThat(context).doesNotHaveBean(AwsRekognitionProvider.class);
            ImageModerationService service = context.getBean(ImageModerationService.class);
            assertThat(service.providerName()).isEqualTo("manual");
            assertThat(service.isAutomatic()).isFalse();
            assertThat(service.moderate(new byte[]{1, 2, 3})).isEqualTo(ModerationStatus.PENDING);
        });
    }

    @Test
    void manualCanBeChosenExplicitly(){
        runner.withPropertyValues("app.moderation.provider=manual").run(context -> {
            assertThat(context).hasSingleBean(ManualModerationProvider.class);
            assertThat(context).doesNotHaveBean(AwsRekognitionProvider.class);
        });
    }

    @Test
    void awsIsActiveOnlyWhenConfigured(){
        runner.withPropertyValues("app.moderation.provider=aws").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(AwsRekognitionProvider.class);
            assertThat(context).doesNotHaveBean(ManualModerationProvider.class);
            ImageModerationService service = context.getBean(ImageModerationService.class);
            assertThat(service.providerName()).isEqualTo("aws");
            assertThat(service.isAutomatic()).isTrue();
        });
    }

    @Test
    void anUnknownProviderStopsTheStart(){
        runner.withPropertyValues("app.moderation.provider=rekognition").run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).rootCause()
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.moderation.provider must be 'manual' or 'aws'");
        });
    }
}
