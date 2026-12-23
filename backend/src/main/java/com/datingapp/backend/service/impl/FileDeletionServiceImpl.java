package com.datingapp.backend.service.impl;

import com.datingapp.backend.model.FileDeletion;
import com.datingapp.backend.records.FileDeletionsScheduledEvent;
import com.datingapp.backend.repository.FileDeletionRepository;
import com.datingapp.backend.service.FileDeletionService;
import com.datingapp.backend.service.FileStorageService;

import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

@Slf4j
@Service
public class FileDeletionServiceImpl implements FileDeletionService {

    private static final Duration MAX_DELAY = Duration.ofHours(24);
    private static final int BATCH = 100;

    private final FileDeletionRepository repository;
    private final FileStorageService storage;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    /** This bean's proxy, so retryDue() runs each attempt() in its own transaction. */
    private final FileDeletionService self;

    public FileDeletionServiceImpl(FileDeletionRepository repository, FileStorageService storage, ApplicationEventPublisher events,
                                   Clock clock, @Lazy @Autowired FileDeletionService self){
        this.repository = repository;
        this.storage = storage;
        this.events = events;
        this.clock = clock;
        this.self = self;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void schedule(Collection<String> fileUrls){
        LocalDateTime now = LocalDateTime.now(clock);
        List<Long> ids = fileUrls.stream()
            .filter(Objects::nonNull).filter(url -> !url.isBlank()).distinct()
            .map(url -> {
                FileDeletion row = new FileDeletion();
                row.setFileUrl(url);
                row.setRequestedAt(now);
                row.setNextAttemptAt(now);
                return repository.save(row).getId();
            })
            .toList();
        if(!ids.isEmpty()){
            events.publishEvent(new FileDeletionsScheduledEvent(ids));
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void attempt(Long deletionId){
        FileDeletion row = repository.findById(deletionId).orElse(null);
        if(row == null){
            return; // already done by another attempt
        }
        try{
            storage.removeFile(row.getFileUrl());
            repository.delete(row);
        } catch(RuntimeException e){
            int attempts = row.getAttempts() + 1;
            row.setAttempts(attempts);
            row.setLastError(e.getClass().getSimpleName());
            row.setNextAttemptAt(LocalDateTime.now(clock).plus(delayAfter(attempts)));
            if(attempts >= MAX_ATTEMPTS){
                log.error("File deletion {} gave up after {} attempts; the file stays until someone removes it", row.getId(), attempts);
            } else {
                log.warn("File deletion {} failed (attempt {}), will retry", row.getId(), attempts);
            }
        }
    }

    @Override
    @Scheduled(fixedDelayString = "${app.file-deletion.retry-delay:PT5M}", initialDelayString = "${app.file-deletion.retry-delay:PT5M}")
    public int retryDue(){
        List<Long> due = repository.findDueIds(LocalDateTime.now(clock), MAX_ATTEMPTS, PageRequest.of(0, BATCH));
        for(Long id : due){
            self.attempt(id);
        }
        long exhausted = repository.countExhausted(MAX_ATTEMPTS);
        if(exhausted > 0){
            log.error("{} file deletion(s) gave up and need a person (table file_deletions)", exhausted);
        }
        return due.size();
    }

    /** 1, 2, 4, 8 ... minutes, at most a day. */
    static Duration delayAfter(int attempts){
        long minutes = 1L << Math.min(Math.max(attempts - 1, 0), 20);
        Duration delay = Duration.ofMinutes(minutes);
        return delay.compareTo(MAX_DELAY) > 0 ? MAX_DELAY : delay;
    }
}
