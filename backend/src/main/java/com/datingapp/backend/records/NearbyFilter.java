package com.datingapp.backend.records;

import com.datingapp.backend.enums.Gender;
import com.datingapp.backend.enums.RelationshipType;

/**
 * Optional Discover filters for GET /api/users/nearby (F10), applied in the query so paging and counts stay right.
 * Ages are completed years, 18..120 each, minAge &lt;= maxAge (checked by UserServiceImpl); null means no bound.
 */
public record NearbyFilter(Integer minAge, Integer maxAge, Gender gender, RelationshipType relationshipType){

    public static final NearbyFilter NONE = new NearbyFilter(null, null, null, null);

    public static final int MIN_AGE = 18;
    public static final int MAX_AGE = 120;
}
