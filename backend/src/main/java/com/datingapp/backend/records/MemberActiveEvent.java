package com.datingapp.backend.records;

/** A member signed in or renewed the session. */
public record MemberActiveEvent(Long userId, String language){
}
