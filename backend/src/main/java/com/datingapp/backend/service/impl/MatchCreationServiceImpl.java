package com.datingapp.backend.service.impl;

import com.datingapp.backend.enums.NotificationType;
import com.datingapp.backend.model.Match;
import com.datingapp.backend.model.User;
import com.datingapp.backend.repository.MatchRepository;
import com.datingapp.backend.service.MatchCreationService;
import com.datingapp.backend.service.NotificationService;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MatchCreationServiceImpl implements MatchCreationService{

    private final MatchRepository matchRepository;
    private final NotificationService notificationService;

    /**
     * Saves the match and, in the same transaction, both members' notifications (Phase 9, root F5): they commit
     * or roll back together, and the pushes go out only after the commit. This replaced MatchCreatedListener,
     * which wrote the rows after the commit into a transaction that had already finished.
     */
    @Transactional
    public Match createMatchRecord(Match match){
        Match saved = matchRepository.saveAndFlush(match);

        notifyMatched(saved.getUser1(), saved.getUser2(), saved.getId());
        notifyMatched(saved.getUser2(), saved.getUser1(), saved.getId());

        return saved;
    }

    private void notifyMatched(User recipient, User other, Long matchId){
        notificationService.notify(recipient, NotificationType.NEW_MATCH, matchId, "New Match! 🎉",
            "You matched with " + other.getFirstName() + " " + other.getLastName() + "!", true);
    }
}
