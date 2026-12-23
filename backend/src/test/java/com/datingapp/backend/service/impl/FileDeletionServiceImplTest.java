package com.datingapp.backend.service.impl;

import com.datingapp.backend.exception.FileStorageException;
import com.datingapp.backend.model.FileDeletion;
import com.datingapp.backend.records.FileDeletionsScheduledEvent;
import com.datingapp.backend.repository.FileDeletionRepository;
import com.datingapp.backend.service.FileDeletionService;
import com.datingapp.backend.service.FileStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Phase 7: the deletion outbox removes a row only when its file is gone, and retries with a growing delay. */
@ExtendWith(MockitoExtension.class)
class FileDeletionServiceImplTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 25, 12, 0);

    @Mock private FileDeletionRepository repository;
    @Mock private FileStorageService storage;
    @Mock private ApplicationEventPublisher events;
    @Mock private FileDeletionService self;

    private FileDeletionServiceImpl service;

    @BeforeEach
    void setUp(){
        Clock clock = Clock.fixed(NOW.atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());
        service = new FileDeletionServiceImpl(repository, storage, events, clock, self);
    }

    @Test
    void scheduleWritesOneRowPerDistinctFileAndAnnouncesThem(){
        when(repository.save(any(FileDeletion.class))).thenAnswer(call -> {
            FileDeletion row = call.getArgument(0);
            row.setId((long) row.getFileUrl().length());
            return row;
        });

        service.schedule(java.util.Arrays.asList("/uploads/a.jpg", "/uploads/a.jpg", null, " ", "/uploads/bb.png"));

        ArgumentCaptor<FileDeletionsScheduledEvent> event = ArgumentCaptor.forClass(FileDeletionsScheduledEvent.class);
        verify(events).publishEvent(event.capture());
        assertThat(event.getValue().deletionIds()).hasSize(2);
    }

    @Test
    void aSuccessfulAttemptRemovesTheRow(){
        FileDeletion row = row(0);
        when(repository.findById(7L)).thenReturn(Optional.of(row));

        service.attempt(7L);

        verify(storage).removeFile("/uploads/a.jpg");
        verify(repository).delete(row);
    }

    @Test
    void aFailedAttemptKeepsTheRowAndBacksOff(){
        FileDeletion row = row(2);
        when(repository.findById(7L)).thenReturn(Optional.of(row));
        doThrow(new FileStorageException("disk busy", new java.io.IOException())).when(storage).removeFile("/uploads/a.jpg");

        service.attempt(7L);

        verify(repository, never()).delete(any());
        assertThat(row.getAttempts()).isEqualTo(3);
        assertThat(row.getNextAttemptAt()).isEqualTo(NOW.plusMinutes(4));
        assertThat(row.getLastError()).isEqualTo("FileStorageException").doesNotContain("disk busy");
    }

    @Test
    void theDelayDoublesUpToADay(){
        assertThat(FileDeletionServiceImpl.delayAfter(1)).isEqualTo(Duration.ofMinutes(1));
        assertThat(FileDeletionServiceImpl.delayAfter(2)).isEqualTo(Duration.ofMinutes(2));
        assertThat(FileDeletionServiceImpl.delayAfter(5)).isEqualTo(Duration.ofMinutes(16));
        assertThat(FileDeletionServiceImpl.delayAfter(30)).isEqualTo(Duration.ofHours(24));
    }

    @Test
    void theRetryJobAttemptsEveryDueRowInItsOwnTransaction(){
        when(repository.findDueIds(any(), anyInt(), any())).thenReturn(List.of(3L, 4L));

        assertThat(service.retryDue()).isEqualTo(2);

        // Through the proxy ("self"), so each attempt gets REQUIRES_NEW.
        verify(self).attempt(3L);
        verify(self).attempt(4L);
    }

    @Test
    void aRowAlreadyHandledElsewhereIsIgnored(){
        when(repository.findById(7L)).thenReturn(Optional.empty());

        service.attempt(7L);

        verify(storage, never()).removeFile(any());
    }

    private static FileDeletion row(int attempts){
        FileDeletion row = new FileDeletion();
        row.setId(7L);
        row.setFileUrl("/uploads/a.jpg");
        row.setAttempts(attempts);
        row.setRequestedAt(NOW.minusHours(1));
        row.setNextAttemptAt(NOW);
        return row;
    }
}
