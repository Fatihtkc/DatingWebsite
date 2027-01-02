package com.datingapp.backend.recommendation;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** What moves someone up or down in Discover. Everything else is kept equal in each comparison. */
class MatchScorerTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2027, 1, 2, 12, 0);
    private static final Traits VIEWER = Traits.of("MALE", 30, "sailing and photography", "FRIENDSHIP", "NON_SMOKER", null, null, null);
    private static final Traits WOMAN = Traits.of("FEMALE", 29, null, "FRIENDSHIP", "NON_SMOKER", null, null, null);
    private static final Traits MAN = Traits.of("MALE", 29, null, "FRIENDSHIP", "NON_SMOKER", null, null, null);

    /** Larger than the daily variation can explain. */
    private static final double CLEARLY = MatchScorer.DAILY_VARIATION;

    @Test
    void peopleLikeThoseTheViewerLikesComeFirst(){
        List<Traits> likes = Collections.nCopies(10, WOMAN);
        List<Traits> passes = Collections.nCopies(10, MAN);

        assertThat(score(likes, passes, person(WOMAN))).isGreaterThan(score(likes, passes, person(MAN)) + CLEARLY);
    }

    @Test
    void someoneWhoAlreadyLikedTheViewerComesFirstAndSomeoneWhoPassedLast(){
        double neutral = score(person(WOMAN));

        assertThat(score(new Builder(WOMAN).likedViewer().build())).isGreaterThan(neutral + CLEARLY);
        assertThat(score(new Builder(WOMAN).passedViewer().build())).isLessThan(neutral);
    }

    @Test
    void someoneWhoOnlyLikesAnotherGenderIsUnlikelyToLikeTheViewer(){
        Tally likesWomen = Tally.of(Collections.nCopies(20, WOMAN), VIEWER);
        Tally likesMen = Tally.of(Collections.nCopies(20, MAN), VIEWER);

        assertThat(score(new Builder(WOMAN).likes(likesMen).build())).isGreaterThan(score(new Builder(WOMAN).likes(likesWomen).build()) + CLEARLY);
    }

    @Test
    void nearerMoreRecentAndNewerPeopleAreShownEarlier(){
        double usual = score(person(WOMAN));

        assertThat(score(new Builder(WOMAN).km(90).build())).isLessThan(usual - CLEARLY);
        assertThat(score(new Builder(WOMAN).active(NOW.minusDays(60)).build())).isLessThan(usual - CLEARLY);
        assertThat(score(new Builder(WOMAN).approved(NOW.minusHours(1)).build())).isGreaterThan(usual + CLEARLY);
        assertThat(score(new Builder(WOMAN).approved(NOW.minusDays(30)).build())).as("the bonus is over").isEqualTo(usual);
    }

    @Test
    void popularityAloneDecidesVeryLittle(){
        double unpopular = score(new Builder(WOMAN).received(0, 200).build());
        double popular = score(new Builder(WOMAN).received(200, 0).build());

        assertThat(popular).isGreaterThan(unpopular);
        assertThat(popular - unpopular).isLessThanOrEqualTo(MatchScorer.REPUTATION);
    }

    @Test
    void aProfileWithoutAPhotoCountsHalf(){
        assertThat(score(new Builder(WOMAN).withoutPhoto().build())).isEqualTo(score(person(WOMAN)) * MatchScorer.WITHOUT_PHOTO);
    }

    @Test
    void sharedHobbiesAndPeersHelp(){
        Traits sailor = Traits.of("FEMALE", 29, "Sailing, photography", "FRIENDSHIP", "NON_SMOKER", null, null, null);

        assertThat(score(person(sailor))).isGreaterThan(score(person(WOMAN)));
        assertThat(score(new Builder(WOMAN).peers(3).build())).isGreaterThan(score(person(WOMAN)));
    }

    @Test
    void theOrderIsStableWithinADayAndNoPreferenceSaysNothing(){
        assertThat(MatchScorer.score(1, VIEWER, List.of(), List.of(), person(WOMAN), NOW))
            .isEqualTo(MatchScorer.score(1, VIEWER, List.of(), List.of(), person(WOMAN), NOW));
        assertThat(Traits.of("FEMALE", 29, null, "NO_PREFERENCE", null, null, null, null).lifestyle()).containsOnlyNulls();
    }

    private static double score(Candidate candidate){
        return score(List.of(), List.of(), candidate);
    }

    private static double score(List<Traits> likes, List<Traits> passes, Candidate candidate){
        return MatchScorer.score(1, VIEWER, likes, passes, candidate, NOW);
    }

    private static Candidate person(Traits traits){
        return new Builder(traits).build();
    }

    private static final class Builder {
        private final Traits traits;
        private int km = 3;
        private boolean liked;
        private boolean passed;
        private Tally likes = Tally.NONE;
        private double peers;
        private double likesReceived;
        private int passesReceived;
        private LocalDateTime active = NOW.minusDays(1);
        private LocalDateTime approved;
        private boolean photo = true;

        Builder(Traits traits){ this.traits = traits; }
        Builder km(int value){ km = value; return this; }
        Builder likedViewer(){ liked = true; return this; }
        Builder passedViewer(){ passed = true; return this; }
        Builder likes(Tally value){ likes = value; return this; }
        Builder peers(double value){ peers = value; return this; }
        Builder received(double likeCount, int passCount){ likesReceived = likeCount; passesReceived = passCount; return this; }
        Builder active(LocalDateTime value){ active = value; return this; }
        Builder approved(LocalDateTime value){ approved = value; return this; }
        Builder withoutPhoto(){ photo = false; return this; }

        Candidate build(){
            return new Candidate(7, traits, km, liked, passed, likes, Tally.NONE, peers, likesReceived, passesReceived, active, approved, photo);
        }
    }
}
