package com.datingapp.backend.service.impl;

import com.datingapp.backend.enums.ModerationStatus;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.rekognition.RekognitionClient;
import software.amazon.awssdk.services.rekognition.model.DetectModerationLabelsRequest;
import software.amazon.awssdk.services.rekognition.model.DetectModerationLabelsResponse;
import software.amazon.awssdk.services.rekognition.model.ModerationLabel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The Rekognition provider keeps its Phase 7 behaviour (moved from ImageModerationServiceImpl on 2026-12-21).
 * The client is a Mockito mock: no request ever reaches AWS.
 */
class AwsRekognitionProviderTest {

    private final RekognitionClient client = mock(RekognitionClient.class);
    private final AwsRekognitionProvider provider = new AwsRekognitionProvider(client);

    @Test
    void itIsTheAutomaticAwsProvider(){
        assertThat(provider.name()).isEqualTo("aws");
        assertThat(provider.automatic()).isTrue();
    }

    @Test
    void sendsTheImageBytesWithTheMinimumConfidenceAndApprovesWhenNothingIsFound(){
        when(client.detectModerationLabels(any(DetectModerationLabelsRequest.class)))
            .thenReturn(DetectModerationLabelsResponse.builder().build());

        assertThat(provider.moderate(new byte[]{1, 2, 3})).isEqualTo(ModerationStatus.APPROVED);

        ArgumentCaptor<DetectModerationLabelsRequest> request = ArgumentCaptor.forClass(DetectModerationLabelsRequest.class);
        verify(client).detectModerationLabels(request.capture());
        assertThat(request.getValue().minConfidence()).isEqualTo(ImageModerationPolicy.MIN_CONFIDENCE);
        assertThat(request.getValue().image().bytes().asByteArray()).containsExactly(1, 2, 3);
    }

    @Test
    void explicitContentAtHighConfidenceIsRejected(){
        answer(label("Explicit Nudity", "Explicit", 97f));

        assertThat(provider.moderate(new byte[]{1})).isEqualTo(ModerationStatus.REJECTED);
    }

    @Test
    void suggestiveContentGoesToAModerator(){
        answer(label("Suggestive", "", 88f));

        assertThat(provider.moderate(new byte[]{1})).isEqualTo(ModerationStatus.PENDING);
    }

    @Test
    void allowedLabelsAreApproved(){
        answer(label("Alcohol", "", 99f));

        assertThat(provider.moderate(new byte[]{1})).isEqualTo(ModerationStatus.APPROVED);
    }

    @Test
    void aFailingCallLeavesThePhotoForAModerator(){
        when(client.detectModerationLabels(any(DetectModerationLabelsRequest.class)))
            .thenThrow(SdkClientException.create("Unable to load credentials"));

        assertThat(provider.moderate(new byte[]{1})).isEqualTo(ModerationStatus.PENDING);
    }

    private void answer(ModerationLabel label){
        when(client.detectModerationLabels(any(DetectModerationLabelsRequest.class)))
            .thenReturn(DetectModerationLabelsResponse.builder().moderationLabels(label).build());
    }

    private static ModerationLabel label(String name, String parent, float confidence){
        return ModerationLabel.builder().name(name).parentName(parent).confidence(confidence).build();
    }
}
