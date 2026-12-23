package com.datingapp.backend.service;

import com.datingapp.backend.security.CustomUserDetails;

/**
 * Who may read a stored upload (Phase 7, root issue F3; the owner's access policy):
 * <ul>
 *   <li>an APPROVED member photo: anyone, signed in or not, by its unguessable URL; cacheable publicly;</li>
 *   <li>a PENDING member photo: its owner and staff only;</li>
 *   <li>a REJECTED member photo: nobody (its file is being deleted);</li>
 *   <li>a chat photo (F8): the two members of its conversation, while no block stands between them;</li>
 *   <li>complaint evidence: staff only;</li>
 *   <li>a staff photo: any signed-in account;</li>
 *   <li>anything else, including a file on disk that no row refers to: nobody.</li>
 * </ul>
 * Refusals are indistinguishable from a missing file (404), so nothing reveals that a file exists.
 */
public interface MediaAccessService {

    enum Access {
        /** Serve with {@code Cache-Control: public, max-age=3600}. */
        PUBLIC,
        /** Serve with {@code Cache-Control: private, no-store}. */
        PRIVATE,
        /** Answer 404. */
        DENIED
    }

    /** @param viewer the signed-in account, or null for an anonymous request */
    Access accessTo(String fileName, CustomUserDetails viewer);
}
