package com.datingapp.backend.records;

public record AppealDecidedEvent(String email, boolean accepted, String language) {}
