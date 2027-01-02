package com.datingapp.backend.recommendation;

import java.time.LocalDateTime;

/**
 * Everything the score of one person for one viewer is made of.
 *
 * @param distanceKm    whole kilometres as shown to members; the exact distance never gets here
 * @param likedViewer   they already liked the viewer
 * @param passedViewer  they passed on the viewer (at any time)
 * @param likes         whom they liked, compared with the viewer
 * @param passes        whom they passed on, compared with the viewer
 * @param peerLikes     how strongly people with the viewer's taste liked them (0 = nobody)
 * @param likesReceived likes they got, each weighted by how selective its sender is
 * @param passesReceived passes they got
 */
public record Candidate(long id, Traits traits, int distanceKm, boolean likedViewer, boolean passedViewer,
                        Tally likes, Tally passes, double peerLikes, double likesReceived, int passesReceived,
                        LocalDateTime lastActiveAt, LocalDateTime approvedAt, boolean hasPhoto){
}
