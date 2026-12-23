package com.datingapp.backend.listener;

import com.datingapp.backend.records.FileDeletionsScheduledEvent;
import com.datingapp.backend.service.FileDeletionService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * After the transaction that scheduled deletions commits, tries each one at once (Phase 7). A failure only leaves
 * the outbox row for FileDeletionService.retryDue(); nothing is lost and the caller is never affected.
 * Replaces the earlier best-effort ImageCleanupListener.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FileDeletionListener {

    private final FileDeletionService fileDeletionService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void deleteNow(FileDeletionsScheduledEvent event){
        for(Long id : event.deletionIds()){
            try{
                fileDeletionService.attempt(id);
            } catch(RuntimeException e){
                log.warn("File deletion {} will be retried by the scheduled job", id);
            }
        }
    }
}
