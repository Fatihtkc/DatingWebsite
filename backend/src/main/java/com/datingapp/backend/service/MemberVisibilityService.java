package com.datingapp.backend.service;

import com.datingapp.backend.model.User;

/**
 * Who a member may see and act on (Phase 6a, root issue S5): another member who is approved, not banned, and
 * not blocked in either direction. Members always see themselves. Staff endpoints never go through this.
 * The list queries in UserRepository, UserLikeRepository and MatchRepository apply the same rule in SQL.
 */
public interface MemberVisibilityService {

    boolean isVisible(Long targetId, Long viewerId);

    /** The target if visible to the viewer; otherwise UserNotFoundException (404), never a hint why. */
    User requireVisible(Long targetId, Long viewerId);
}
