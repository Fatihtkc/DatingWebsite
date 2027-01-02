package com.datingapp.backend.service;

import com.datingapp.backend.dto.user.NearbyUserDTO;
import com.datingapp.backend.records.NearbyFilter;

import java.util.List;

public interface DiscoverService {

    /**
     * The best next people for this member, best first: within distanceKm (whole km, 1 to 100) of their stored
     * location, matching the filter, never someone they already liked or passed on in the last 30 days. There are no
     * pages: liking and passing change the list, so the next call simply gives the next people.
     */
    List<NearbyUserDTO> recommend(Long memberId, int distanceKm, NearbyFilter filter, int limit);

    /** Hides someone for 30 days. Passing on someone already liked changes nothing; someone not visible is a 404. */
    void pass(Long memberId, Long passedId);

    /** Takes a pass back; nothing happens when there is none. */
    void undoPass(Long memberId, Long passedId);
}
