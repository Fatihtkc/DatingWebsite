package com.datingapp.backend.service.impl;

import com.datingapp.backend.enums.ModerationStatus;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Turns Rekognition moderation labels into a decision (Phase 7, owner's "balanced" policy). Pure, so it is
 * tested without AWS.
 *
 * Rekognition has two taxonomies: v6 (top level "Explicit Nudity", "Suggestive", ...) and v7, the current
 * default (top level "Explicit", "Non-Explicit Nudity of Intimate parts and Kissing", "Swimwear or
 * Underwear", ...). Both are recognised, by the label's own name first and by its parent's name when the name
 * is not listed. Before Phase 7 only a few v6 leaf names were checked, so v7 explicit labels passed.
 *
 * <ul>
 *   <li>REJECT (the upload is refused): explicit sexual content, graphic violence and gore, hate symbols,
 *       at {@value #REJECT_CONFIDENCE}% confidence or more. Below that, the same labels go to review.</li>
 *   <li>REVIEW (stored as PENDING, moderators decide): non-explicit nudity and suggestive content, visually
 *       disturbing content, weapons and other violence, self-harm, drugs, rude gestures, and any label this
 *       class does not know.</li>
 *   <li>ALLOW: swimwear and underwear, alcohol, tobacco, gambling.</li>
 * </ul>
 * The strictest outcome over all labels wins.
 */
public final class ImageModerationPolicy {

    /** Labels are requested from this confidence; weaker signals are not returned at all. */
    public static final float MIN_CONFIDENCE = 50.0f;
    /** A reject-category label below this confidence is sent to review instead. */
    public static final float REJECT_CONFIDENCE = 80.0f;

    public record Label(String name, String parentName, float confidence){}

    private enum Verdict { ALLOW, REVIEW, REJECT }

    private static final Set<String> REJECT = Set.of(
        // v7
        "explicit", "explicit nudity", "exposed male genitalia", "exposed female genitalia", "exposed buttocks or anus",
        "exposed female nipple", "explicit sexual activity", "sex toys", "graphic violence", "blood & gore",
        "hate symbols", "nazi party", "white supremacy", "extremist",
        // v6
        "nudity", "graphic male nudity", "graphic female nudity", "sexual activity", "illustrated explicit nudity",
        "adult toys", "graphic violence or gore");

    private static final Set<String> REVIEW = Set.of(
        // v7
        "non-explicit nudity of intimate parts and kissing", "non-explicit nudity", "bare back", "exposed male nipple",
        "partially exposed buttocks", "partially exposed female breast", "implied nudity", "obstructed intimate parts",
        "obstructed female nipple", "obstructed male genitalia", "kissing on the lips", "violence", "weapons",
        "weapon violence", "physical violence", "self-harm", "explosions and blasts", "visually disturbing",
        "death and emaciation", "emaciated bodies", "corpses", "crashes", "air crash", "drugs & tobacco",
        "products", "drug products", "drug use", "pills", "drug paraphernalia", "drugs & tobacco paraphernalia & use",
        "rude gestures", "middle finger",
        // v6
        "suggestive", "partial nudity", "revealing clothes", "self injury", "hanging", "drugs");

    private static final Set<String> ALLOW = Set.of(
        // v7
        "swimwear or underwear", "female swimwear or underwear", "male swimwear or underwear", "alcohol",
        "alcohol use", "alcoholic beverages", "drinking", "tobacco", "tobacco products", "smoking", "gambling");
        // (v6 uses the same names for these: "Alcohol", "Tobacco", "Gambling", "Female Swimwear Or Underwear".)

    private ImageModerationPolicy(){}

    public static ModerationStatus decide(List<Label> labels){
        Verdict result = Verdict.ALLOW;
        for(Label label : labels){
            Verdict verdict = verdictFor(label);
            if(verdict.ordinal() > result.ordinal()){
                result = verdict;
            }
        }
        return switch(result){
            case ALLOW -> ModerationStatus.APPROVED;
            case REVIEW -> ModerationStatus.PENDING;
            case REJECT -> ModerationStatus.REJECTED;
        };
    }

    private static Verdict verdictFor(Label label){
        Verdict byCategory = category(normalize(label.name()));
        if(byCategory == null){
            byCategory = category(normalize(label.parentName()));
        }
        if(byCategory == null){
            // Every moderation label is a sensitive category; one this class does not know goes to a person.
            return Verdict.REVIEW;
        }
        if(byCategory == Verdict.REJECT && label.confidence() < REJECT_CONFIDENCE){
            return Verdict.REVIEW;
        }
        return byCategory;
    }

    private static Verdict category(String name){
        if(name == null || name.isEmpty()){
            return null;
        }
        if(REJECT.contains(name)){
            return Verdict.REJECT;
        }
        if(REVIEW.contains(name)){
            return Verdict.REVIEW;
        }
        if(ALLOW.contains(name)){
            return Verdict.ALLOW;
        }
        return null;
    }

    private static String normalize(String value){
        return value == null ? null : value.trim().toLowerCase(Locale.ROOT);
    }
}
