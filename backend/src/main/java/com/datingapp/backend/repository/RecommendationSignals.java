package com.datingapp.backend.repository;

import com.datingapp.backend.model.User;
import com.datingapp.backend.recommendation.Candidate;
import com.datingapp.backend.recommendation.Tally;
import com.datingapp.backend.recommendation.Traits;
import com.datingapp.backend.projection.NearbyUserProjection;

import lombok.RequiredArgsConstructor;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Reads what the Discover order is calculated from (MatchScorer): a fixed number of queries, whatever the number of candidates. */
@Repository
@RequiredArgsConstructor
public class RecommendationSignals {

    /** The viewer's latest likes and passes that count; older ones say little about their taste today. */
    private static final int RECENT_CHOICES = 100;
    private static final int PEERS = 50;
    /** A like counts half when its sender has liked this many people. */
    private static final int SELECTIVITY = 50;

    private static final String SAME_AS_VIEWER = """
            COUNT(*) AS total,
            COALESCE(SUM(u.gender = :gender), 0) AS same_gender,
            COALESCE(SUM(ABS(TIMESTAMPDIFF(YEAR, u.birth_date, :today) - :age) <= :similarAge), 0) AS similar_age,
            COALESCE(SUM(u.relationship_type = :trait0), 0) AS trait0,
            COALESCE(SUM(u.smoke = :trait1), 0) AS trait1,
            COALESCE(SUM(u.alcohol = :trait2), 0) AS trait2,
            COALESCE(SUM(u.diet = :trait3), 0) AS trait3,
            COALESCE(SUM(u.body_type = :trait4), 0) AS trait4
        """;

    private final NamedParameterJdbcTemplate jdbc;

    public List<Traits> recentlyLiked(long viewerId, LocalDate today){
        return choices("user_likes", "liker_id", "liked_id", "liked_at", viewerId, today);
    }

    public List<Traits> recentlyPassed(long viewerId, LocalDate today){
        return choices("user_passes", "passer_id", "passed_id", "passed_at", viewerId, today);
    }

    private List<Traits> choices(String table, String by, String of, String at, long viewerId, LocalDate today){
        // The names are constants of this class, never input.
        return jdbc.query("""
            SELECT u.gender, TIMESTAMPDIFF(YEAR, u.birth_date, :today) AS age, u.hobbies,
                   u.relationship_type, u.smoke, u.alcohol, u.diet, u.body_type
            FROM %s c JOIN users u ON u.id = c.%s
            WHERE c.%s = :viewer AND u.deleted_at IS NULL
            ORDER BY c.%s DESC LIMIT %d
            """.formatted(table, of, by, at, RECENT_CHOICES),
            Map.of("viewer", viewerId, "today", today),
            (row, n) -> Traits.of(row.getString("gender"), row.getInt("age"), row.getString("hobbies"),
                row.getString("relationship_type"), row.getString("smoke"), row.getString("alcohol"), row.getString("diet"), row.getString("body_type")));
    }

    public List<Candidate> candidates(User viewer, List<NearbyUserProjection> people, LocalDate today){
        if (people.isEmpty()){
            return List.of();
        }

        Traits viewerTraits = Traits.of(viewer, today);
        MapSqlParameterSource params = new MapSqlParameterSource()
            .addValue("viewer", viewer.getId())
            .addValue("ids", people.stream().map(NearbyUserProjection::getId).toList())
            .addValue("today", today)
            .addValue("gender", viewerTraits.gender())
            .addValue("age", viewerTraits.age())
            .addValue("similarAge", Traits.SIMILAR_AGE_YEARS);
        for (int i = 0; i < viewerTraits.lifestyle().size(); i++){
            params.addValue("trait" + i, viewerTraits.lifestyle().get(i));
        }

        Map<Long, Tally> likes = tallies("user_likes", "liker_id", "liked_id", params);
        Map<Long, Tally> passes = tallies("user_passes", "passer_id", "passed_id", params);
        Set<Long> likedViewer = ids("SELECT liker_id FROM user_likes WHERE liked_id = :viewer AND liker_id IN (:ids)", params);
        Set<Long> passedViewer = ids("SELECT passer_id FROM user_passes WHERE passed_id = :viewer AND passer_id IN (:ids)", params);
        Set<Long> withPhoto = ids("SELECT DISTINCT user_id FROM user_images WHERE moderation_status = 'APPROVED' AND user_id IN (:ids)", params);
        Map<Long, Double> peerLikes = peerLikes(params);
        Map<Long, Double> likesReceived = numbers("""
            SELECT l.liked_id AS id, SUM(:selectivity / (:selectivity + sender.likes)) AS value
            FROM user_likes l
            JOIN (SELECT liker_id, COUNT(*) AS likes FROM user_likes
                  WHERE liker_id IN (SELECT liker_id FROM user_likes WHERE liked_id IN (:ids))
                  GROUP BY liker_id) sender ON sender.liker_id = l.liker_id
            WHERE l.liked_id IN (:ids) GROUP BY l.liked_id
            """, params.addValue("selectivity", SELECTIVITY));
        Map<Long, Double> passesReceived = numbers(
            "SELECT passed_id AS id, COUNT(*) AS value FROM user_passes WHERE passed_id IN (:ids) GROUP BY passed_id", params);

        return people.stream().map(person -> {
            Long id = person.getId();
            return new Candidate(id, Traits.of(person, today), Math.toIntExact(person.getDistance()),
                likedViewer.contains(id), passedViewer.contains(id),
                likes.getOrDefault(id, Tally.NONE), passes.getOrDefault(id, Tally.NONE),
                peerLikes.getOrDefault(id, 0.0), likesReceived.getOrDefault(id, 0.0), passesReceived.getOrDefault(id, 0.0).intValue(),
                person.getLastActiveAt(), person.getApprovedAt(), withPhoto.contains(id));
        }).toList();
    }

    /** Whom each candidate liked or passed on, compared with the viewer. */
    private Map<Long, Tally> tallies(String table, String by, String of, MapSqlParameterSource params){
        Map<Long, Tally> result = new HashMap<>();
        jdbc.query("SELECT c.%s AS id, %s FROM %s c JOIN users u ON u.id = c.%s WHERE c.%s IN (:ids) GROUP BY c.%s"
            .formatted(by, SAME_AS_VIEWER, table, of, by, by), params, row -> {
                List<Integer> lifestyle = new ArrayList<>();
                for (int i = 0; i < 5; i++){
                    lifestyle.add(row.getInt("trait" + i));
                }
                result.put(row.getLong("id"), new Tally(row.getInt("total"), row.getInt("same_gender"), row.getInt("similar_age"), lifestyle));
            });
        return result;
    }

    /**
     * Collaborative part: peers are the members who liked the same people as the viewer. Each candidate gets the sum
     * of the peers who liked them, a peer counting by how much of their own liking overlaps with the viewer's.
     */
    private Map<Long, Double> peerLikes(MapSqlParameterSource params){
        Map<Long, Double> overlaps = numbers("""
            SELECT peer.liker_id AS id, COUNT(*) AS value
            FROM (SELECT liked_id FROM user_likes WHERE liker_id = :viewer ORDER BY liked_at DESC LIMIT %d) mine
            JOIN user_likes peer ON peer.liked_id = mine.liked_id AND peer.liker_id <> :viewer
            GROUP BY peer.liker_id ORDER BY value DESC, peer.liker_id LIMIT %d
            """.formatted(RECENT_CHOICES, PEERS), params);
        if (overlaps.isEmpty()){
            return Map.of();
        }
        params.addValue("peers", overlaps.keySet());
        Map<Long, Double> totals = numbers("SELECT liker_id AS id, COUNT(*) AS value FROM user_likes WHERE liker_id IN (:peers) GROUP BY liker_id", params);

        Map<Long, Double> result = new HashMap<>();
        jdbc.query("SELECT liker_id, liked_id FROM user_likes WHERE liker_id IN (:peers) AND liked_id IN (:ids)", params, row -> {
            long peer = row.getLong("liker_id");
            result.merge(row.getLong("liked_id"), overlaps.get(peer) / Math.sqrt(totals.getOrDefault(peer, 1.0) * overlaps.size()), Double::sum);
        });
        return result;
    }

    private Set<Long> ids(String sql, MapSqlParameterSource params){
        return new HashSet<>(jdbc.queryForList(sql, params, Long.class));
    }

    private Map<Long, Double> numbers(String sql, MapSqlParameterSource params){
        Map<Long, Double> result = new HashMap<>();
        RowMapper<Void> put = (ResultSet row, int n) -> putNumber(result, row);
        jdbc.query(sql, params, put);
        return result;
    }

    private static Void putNumber(Map<Long, Double> result, ResultSet row) throws SQLException {
        result.put(row.getLong("id"), row.getDouble("value"));
        return null;
    }
}
