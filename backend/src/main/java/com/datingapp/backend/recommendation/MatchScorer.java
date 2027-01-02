package com.datingapp.backend.recommendation;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Orders the people in Discover for one viewer: how well two people are likely to fit, in both directions, rather
 * than one popularity number for each person. Pure calculation, no database; the score never leaves the server.
 *
 * <pre>
 * taste        0.30  resembles the people the viewer likes, and people with the same taste like them
 * reciprocity  0.30  they already like the viewer, or the viewer resembles the people they like
 * distance     0.15  nearer is better (whole kilometres only)
 * activity     0.15  was here recently
 * hobbies      0.05  shared words in their hobbies
 * reputation   0.05  likes received against passes received
 * </pre>
 *
 * New members get a bonus that fades over two weeks (nobody has judged them yet), a profile without an approved
 * photo counts half, and a small daily variation keeps the order from being the same every day.
 */
public final class MatchScorer {

    static final double TASTE = 0.30;
    static final double RECIPROCITY = 0.30;
    static final double DISTANCE = 0.15;
    static final double ACTIVITY = 0.15;
    static final double HOBBIES = 0.05;
    static final double REPUTATION = 0.05;

    static final double NEW_MEMBER_BONUS = 0.15;
    static final int NEW_MEMBER_DAYS = 14;
    static final double DAILY_VARIATION = 0.05;
    static final double WITHOUT_PHOTO = 0.5;

    private static final double DISTANCE_SCALE_KM = 25;
    private static final double ACTIVITY_SCALE_DAYS = 14;
    /** Someone who has not been here since activity is recorded: about three weeks away. */
    private static final double UNKNOWN_ACTIVITY = 0.2;
    private static final double PASSED_ON_VIEWER = 0.1;

    private MatchScorer(){
    }

    /**
     * @param viewerLikes  people the viewer liked lately
     * @param viewerPasses people the viewer passed on lately
     */
    public static double score(long viewerId, Traits viewer, List<Traits> viewerLikes, List<Traits> viewerPasses,
                               Candidate candidate, LocalDateTime now){

        double score = TASTE * taste(viewerLikes, viewerPasses, candidate)
            + RECIPROCITY * reciprocity(viewer, candidate)
            + DISTANCE * Math.exp(-(candidate.distanceKm() - 1) / DISTANCE_SCALE_KM)
            + ACTIVITY * activity(candidate.lastActiveAt(), now)
            + HOBBIES * Math.min(1, sharedHobbies(viewer, candidate.traits()) / 2.0)
            // Ten imaginary answers, half of them likes, keep a few early votes from deciding anything.
            + REPUTATION * (candidate.likesReceived() + 5) / (candidate.likesReceived() + candidate.passesReceived() + 10)
            + newMemberBonus(candidate.approvedAt(), now)
            + DAILY_VARIATION * new SplittableRandom(viewerId * 1_000_003 + candidate.id() * 31 + now.toLocalDate().toEpochDay()).nextDouble();

        return candidate.hasPhoto() ? score : score * WITHOUT_PHOTO;
    }

    private static double taste(List<Traits> viewerLikes, List<Traits> viewerPasses, Candidate candidate){
        double resembles = fit(Tally.of(viewerLikes, candidate.traits()), Tally.of(viewerPasses, candidate.traits()), candidate.traits());
        double likedByPeers = candidate.peerLikes() / (candidate.peerLikes() + 1);
        return 0.7 * resembles + 0.3 * likedByPeers;
    }

    private static double reciprocity(Traits viewer, Candidate candidate){
        if (candidate.likedViewer()){
            return 1;
        }
        if (candidate.passedViewer()){
            return PASSED_ON_VIEWER;
        }
        // Someone who likes few people is less likely to like this one.
        double likesPeople = (candidate.likes().total() + 5.0) / (candidate.likes().total() + candidate.passes().total() + 10.0);
        return fit(candidate.likes(), candidate.passes(), viewer) * (0.5 + 0.5 * likesPeople);
    }

    /**
     * 0..1: how well a person fits what someone likes. Gender is a factor of its own, because it usually decides;
     * the other traits are averaged. Each is counted with a few imaginary answers, so little data stays near neutral.
     */
    static double fit(Tally likes, Tally passes, Traits person){
        double gender = person.gender() == null ? 1 : Math.min(1, 2 * (likes.sameGender() + 2.0) / (likes.total() + 4.0));

        double sum = 0;
        int known = 0;
        if (person.age() != null){
            sum += affinity(likes.similarAge(), passes.similarAge(), likes.total());
            known++;
        }
        for (int i = 0; i < person.lifestyle().size(); i++){
            if (person.lifestyle().get(i) != null){
                sum += affinity(likes.sameLifestyle().get(i), passes.sameLifestyle().get(i), likes.total());
                known++;
            }
        }
        return gender * (known == 0 ? affinity(0, 0, 0) : sum / known);
    }

    /** Half: how often such people get a like. Half: how large their share of all likes is. */
    private static double affinity(int liked, int passed, int likesTotal){
        return 0.5 * (liked + 1.0) / (liked + passed + 2.0) + 0.5 * (liked + 1.0) / (likesTotal + 3.0);
    }

    private static double activity(LocalDateTime lastActiveAt, LocalDateTime now){
        return lastActiveAt == null ? UNKNOWN_ACTIVITY : Math.exp(-daysBetween(lastActiveAt, now) / ACTIVITY_SCALE_DAYS);
    }

    private static double newMemberBonus(LocalDateTime approvedAt, LocalDateTime now){
        return approvedAt == null ? 0 : NEW_MEMBER_BONUS * Math.max(0, 1 - daysBetween(approvedAt, now) / NEW_MEMBER_DAYS);
    }

    private static double daysBetween(LocalDateTime from, LocalDateTime to){
        return Math.max(0, Duration.between(from, to).toMinutes() / (24.0 * 60));
    }

    private static long sharedHobbies(Traits a, Traits b){
        return a.hobbies().stream().filter(b.hobbies()::contains).count();
    }
}
