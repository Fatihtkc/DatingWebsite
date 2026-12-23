package com.datingapp.backend.service.impl;

import com.datingapp.backend.enums.ModerationStatus;
import com.datingapp.backend.service.ModerationProvider;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.rekognition.RekognitionClient;
import software.amazon.awssdk.services.rekognition.model.*;

import java.util.List;

/**
 * Amazon Rekognition screening (Phase 7; moved here unchanged from ImageModerationServiceImpl on 2026-12-21).
 * Active only with {@code app.moderation.provider=aws}; the client is built only then. Credentials come from the
 * AWS default chain, the region from {@code aws.rekognition.region}. The decision lives in ImageModerationPolicy
 * (both Rekognition taxonomies, name and parent name). Any failure leaves the photo PENDING for a moderator.
 */
@Component
@ConditionalOnProperty(name = "app.moderation.provider", havingValue = "aws")
public class AwsRekognitionProvider implements ModerationProvider {

    private static final Logger log = LoggerFactory.getLogger(AwsRekognitionProvider.class);

    private final RekognitionClient rekognitionClient;

    @Autowired
    public AwsRekognitionProvider(@Value("${aws.rekognition.region}") String region){
        this(RekognitionClient.builder().region(Region.of(region)).build());
    }

    /** For tests: a client that never reaches AWS. */
    AwsRekognitionProvider(RekognitionClient rekognitionClient){
        this.rekognitionClient = rekognitionClient;
    }

    @Override
    public String name(){
        return "aws";
    }

    @Override
    public boolean automatic(){
        return true;
    }

    @Override
    public ModerationStatus moderate(byte[] imageBytes){

        try{
            Image image = Image.builder()
                .bytes(SdkBytes.fromByteArray(imageBytes)).build();

            DetectModerationLabelsRequest request = DetectModerationLabelsRequest.builder()
                .image(image).minConfidence(ImageModerationPolicy.MIN_CONFIDENCE).build();

            DetectModerationLabelsResponse response = rekognitionClient.detectModerationLabels(request);

            List<ImageModerationPolicy.Label> labels = response.moderationLabels().stream()
                .map(label -> new ImageModerationPolicy.Label(label.name(), label.parentName(),
                    label.confidence() == null ? 0f : label.confidence()))
                .toList();

            ModerationStatus decision = ImageModerationPolicy.decide(labels);

            if (decision != ModerationStatus.APPROVED){
                // Label names and confidences only; never the image or who uploaded it.
                log.info("Image moderation: {} (labels: {})", decision,
                    labels.stream().map(label -> label.name() + "/" + label.parentName() + "@" + Math.round(label.confidence())).toList());
            }

            return decision;

        } catch (Exception e){
            log.error("Rekognition call failed.", e);
            return ModerationStatus.PENDING;
        }
    }
}
