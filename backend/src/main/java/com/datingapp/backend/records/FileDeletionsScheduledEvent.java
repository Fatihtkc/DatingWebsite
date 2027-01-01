package com.datingapp.backend.records;

import java.util.List;

/** Published with new outbox rows; handled after commit to try the deletions at once (Phase 7). */
public record FileDeletionsScheduledEvent(List<Long> deletionIds){
}
