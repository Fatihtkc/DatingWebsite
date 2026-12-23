package com.datingapp.backend.service.impl;

import com.datingapp.backend.enums.ModerationStatus;
import com.datingapp.backend.service.impl.ImageModerationPolicy.Label;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 7: the owner's "balanced" policy over both Rekognition taxonomies. Before Phase 7 only some v6 leaf names
 * were checked, so these v7 explicit labels were APPROVED.
 */
class ImageModerationPolicyTest {

    private static ModerationStatus decide(Label... labels){
        return ImageModerationPolicy.decide(List.of(labels));
    }

    @Test
    void noLabelsMeansApproved(){
        assertThat(decide()).isEqualTo(ModerationStatus.APPROVED);
    }

    @Test
    void explicitContentIsRejectedInBothTaxonomies(){
        // v7
        assertThat(decide(new Label("Exposed Female Genitalia", "Explicit Nudity", 97f))).isEqualTo(ModerationStatus.REJECTED);
        assertThat(decide(new Label("Explicit Sexual Activity", "Explicit", 91f))).isEqualTo(ModerationStatus.REJECTED);
        assertThat(decide(new Label("Explicit", "", 88f))).isEqualTo(ModerationStatus.REJECTED);
        // v6
        assertThat(decide(new Label("Graphic Female Nudity", "Explicit Nudity", 95f))).isEqualTo(ModerationStatus.REJECTED);
        assertThat(decide(new Label("Explicit Nudity", "", 99f))).isEqualTo(ModerationStatus.REJECTED);
    }

    @Test
    void aChildLabelThisPolicyDoesNotKnowFollowsItsParent(){
        // A future v7 child under "Explicit" is still rejected.
        assertThat(decide(new Label("Some New Explicit Child", "Explicit", 90f))).isEqualTo(ModerationStatus.REJECTED);
        assertThat(decide(new Label("Some New Suggestive Child", "Suggestive", 90f))).isEqualTo(ModerationStatus.PENDING);
    }

    @Test
    void graphicViolenceAndHateSymbolsAreRejected(){
        assertThat(decide(new Label("Graphic Violence", "Violence", 92f))).isEqualTo(ModerationStatus.REJECTED);
        assertThat(decide(new Label("Blood & Gore", "Violence", 85f))).isEqualTo(ModerationStatus.REJECTED);
        assertThat(decide(new Label("Nazi Party", "Hate Symbols", 90f))).isEqualTo(ModerationStatus.REJECTED);
    }

    @Test
    void aWeakRejectSignalGoesToAPersonInstead(){
        assertThat(decide(new Label("Explicit Sexual Activity", "Explicit", 62f))).isEqualTo(ModerationStatus.PENDING);
    }

    @Test
    void reviewCategoriesArePending(){
        assertThat(decide(new Label("Non-Explicit Nudity of Intimate parts and Kissing", "", 90f))).isEqualTo(ModerationStatus.PENDING);
        assertThat(decide(new Label("Revealing Clothes", "Suggestive", 80f))).isEqualTo(ModerationStatus.PENDING);
        assertThat(decide(new Label("Weapons", "Violence", 90f))).isEqualTo(ModerationStatus.PENDING);
        assertThat(decide(new Label("Emaciated Bodies", "Visually Disturbing", 70f))).isEqualTo(ModerationStatus.PENDING);
        assertThat(decide(new Label("Pills", "Drugs & Tobacco", 70f))).isEqualTo(ModerationStatus.PENDING);
        assertThat(decide(new Label("Middle Finger", "Rude Gestures", 90f))).isEqualTo(ModerationStatus.PENDING);
    }

    @Test
    void allowedCategoriesAreApprovedEvenUnderAReviewParent(){
        assertThat(decide(new Label("Swimwear or Underwear", "", 95f))).isEqualTo(ModerationStatus.APPROVED);
        // v6: the leaf is allowed even though its parent "Suggestive" is a review category.
        assertThat(decide(new Label("Female Swimwear Or Underwear", "Suggestive", 95f))).isEqualTo(ModerationStatus.APPROVED);
        assertThat(decide(new Label("Alcoholic Beverages", "Alcohol", 90f))).isEqualTo(ModerationStatus.APPROVED);
        // v7: tobacco is allowed although its parent "Drugs & Tobacco" is reviewed.
        assertThat(decide(new Label("Smoking", "Drugs & Tobacco", 90f))).isEqualTo(ModerationStatus.APPROVED);
        assertThat(decide(new Label("Gambling", "", 90f))).isEqualTo(ModerationStatus.APPROVED);
    }

    @Test
    void anUnknownLabelGoesToAPerson(){
        assertThat(decide(new Label("Something Rekognition Adds Later", "Something New", 90f))).isEqualTo(ModerationStatus.PENDING);
    }

    @Test
    void theStrictestLabelWinsAndCaseDoesNotMatter(){
        assertThat(decide(new Label("Swimwear or Underwear", "", 99f), new Label("weapons", "VIOLENCE", 80f)))
            .isEqualTo(ModerationStatus.PENDING);
        assertThat(decide(new Label("weapons", "violence", 80f), new Label("EXPLICIT", null, 99f)))
            .isEqualTo(ModerationStatus.REJECTED);
    }
}
