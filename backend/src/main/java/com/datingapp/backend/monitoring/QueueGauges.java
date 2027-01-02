package com.datingapp.backend.monitoring;

import com.datingapp.backend.enums.ComplaintStatus;
import com.datingapp.backend.enums.ModerationStatus;
import com.datingapp.backend.repository.ComplaintRepository;
import com.datingapp.backend.repository.FileDeletionRepository;
import com.datingapp.backend.repository.UserImageRepository;
import com.datingapp.backend.repository.UserRepository;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionConnectedEvent;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

/** Work that waits for a person or a retry, and open chat connections. Counted once a minute, not per scrape. */
@Component
public class QueueGauges {

    private final UserImageRepository images;
    private final UserRepository users;
    private final ComplaintRepository complaints;
    private final FileDeletionRepository fileDeletions;

    private final AtomicLong pendingPhotos = new AtomicLong();
    private final AtomicLong pendingMembers = new AtomicLong();
    private final AtomicLong openComplaints = new AtomicLong();
    private final AtomicLong waitingFileDeletions = new AtomicLong();
    private final Set<String> chatSessions = ConcurrentHashMap.newKeySet();

    public QueueGauges(MeterRegistry registry, UserImageRepository images, UserRepository users,
            ComplaintRepository complaints, FileDeletionRepository fileDeletions){
        this.images = images;
        this.users = users;
        this.complaints = complaints;
        this.fileDeletions = fileDeletions;
        queue(registry, "photos", pendingPhotos);
        queue(registry, "members", pendingMembers);
        queue(registry, "complaints", openComplaints);
        queue(registry, "file_deletions", waitingFileDeletions);
        Gauge.builder("soulm.chat.sessions", chatSessions, Set::size)
            .description("Open chat connections of this instance").register(registry);
    }

    private static void queue(MeterRegistry registry, String name, AtomicLong value){
        Gauge.builder("soulm.queue.size", value, AtomicLong::get).tag("queue", name)
            .description("Items waiting for a moderator or a retry").register(registry);
    }

    @Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT10S")
    public void refresh(){
        pendingPhotos.set(images.countByModerationStatus(ModerationStatus.PENDING));
        pendingMembers.set(users.countByApprovedFalseAndBannedFalseAndDeletedAtIsNull());
        openComplaints.set(complaints.countByStatus(ComplaintStatus.OPEN));
        waitingFileDeletions.set(fileDeletions.count());
    }

    @EventListener
    public void connected(SessionConnectedEvent event){
        Object id = event.getMessage().getHeaders().get("simpSessionId");
        if (id != null){
            chatSessions.add(id.toString());
        }
    }

    @EventListener
    public void disconnected(SessionDisconnectEvent event){
        chatSessions.remove(event.getSessionId());
    }
}
