package com.datingapp.backend.service.impl;

import com.datingapp.backend.repository.UserPassRepository;
import com.datingapp.backend.dto.match.MatchDTO;
import com.datingapp.backend.exception.ConflictException;
import com.datingapp.backend.mapper.MatchMapper;
import com.datingapp.backend.model.Match;
import com.datingapp.backend.model.User;
import com.datingapp.backend.model.UserImage;
import com.datingapp.backend.model.UserLike;
import com.datingapp.backend.repository.MatchRepository;
import com.datingapp.backend.repository.UserLikeRepository;
import com.datingapp.backend.service.MatchCreationService;
import com.datingapp.backend.service.MatchService;
import com.datingapp.backend.service.MemberVisibilityService;
import com.datingapp.backend.service.UserImageService;

import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class MatchServiceImpl implements MatchService {

    private final MatchRepository matchRepository;
    private final UserLikeRepository likeRepository;
    private final UserPassRepository passRepository;
    private final MatchMapper matchMapper;
    private final UserImageService userImageService;
    private final MatchCreationService matchCreationService;
    private final MemberVisibilityService memberVisibilityService;


    @Override
    @Transactional(readOnly = true)
    public Page<MatchDTO> getMatchesForUser(Long userId, Pageable pageable){

        // Phase 6a: matches with someone since banned or unapproved are hidden, not deleted.
        Page<Match> matches = matchRepository.findVisibleByUserId(userId, pageable);

        List<User> users = matches.getContent().stream()
                .flatMap(match -> java.util.stream.Stream.of(match.getUser1(),match.getUser2()))
                .filter(Objects::nonNull).distinct().toList();

        Map<Long, List<UserImage>> imagesByUserId = userImageService.loadApprovedImages(users);

        return matches.map(match -> matchMapper.toDTO(match, userId, imagesByUserId));
    }

    @Override
    public boolean isMatched(Long userId1, Long userId2){

        Long smallerId = Math.min(userId1, userId2);
        Long largerId = Math.max(userId1, userId2);

        return matchRepository.findByUser1IdAndUser2Id(smallerId, largerId).isPresent();
    }

    @Transactional
    @Override
    public void deleteMatch(Long matchId, Long userId){

        Match match = matchRepository.findById(matchId)
            .filter(found -> found.getUser1().getId().equals(userId) || found.getUser2().getId().equals(userId))
            .orElseThrow(() -> new AccessDeniedException("You cannot delete this match."));

        Long user1Id = match.getUser1().getId();
        Long user2Id = match.getUser2().getId();

        // Phase 9 (root F7): an unmatch also removes both likes, so a later POST /api/matches cannot bring the match
        // back. The conversation stays, read-only: sending needs a match (MessageServiceImpl.saveMessage).
        matchRepository.deleteBetween(user1Id, user2Id);
        likeRepository.deleteBetween(user1Id, user2Id);

        // Whoever ended it does not want to meet the same person in Discover the next minute.
        passRepository.record(userId, userId.equals(user1Id) ? user2Id : user1Id, LocalDateTime.now());
    }

    @Override
    @Transactional
    public MatchDTO createMatch(Long userId1, Long userId2){

        if(userId1 == null || userId2 == null || userId1.equals(userId2)){
            throw new IllegalArgumentException("Invalid user IDs.");
        }

        // Phase 6a: likes made before a ban or a block must not turn into a match. userId1 is the caller.
        memberVisibilityService.requireVisible(userId2, userId1);

        UserLike like1 = likeRepository.findByLikerIdAndLikedId(userId1, userId2).orElseThrow(() -> new ConflictException("User1 hasn't liked User2"));
        UserLike like2 = likeRepository.findByLikerIdAndLikedId(userId2, userId1).orElseThrow(() -> new ConflictException("User2 hasn't liked User1"));
    
        Match existingMatch = findExistingMatch(userId1, userId2);
        if (existingMatch != null){
            return matchMapper.toDTO(existingMatch, userId1);
        }
    
        Match match = new Match();
        if (userId1 < userId2){
            match.setUser1(like1.getLiker());
            match.setUser2(like2.getLiker());
        } else{
            match.setUser1(like2.getLiker());
            match.setUser2(like1.getLiker());
        }
        match.setMatchedAt(LocalDateTime.now());

        Match saved;
        try {
            saved = matchCreationService.createMatchRecord(match);
        } catch (DataIntegrityViolationException ex){
            Match existing = findExistingMatch(userId1, userId2);

            if (existing != null) {
                return matchMapper.toDTO(existing, userId1);
            }
            throw ex;
        }

        return matchMapper.toDTO(saved, userId1);
    }
    
    private Match findExistingMatch(Long userId1, Long userId2){

        return matchRepository.findByUser1IdAndUser2Id(userId1, userId2).or(() -> matchRepository
            .findByUser1IdAndUser2Id(userId2, userId1)).orElse(null);
    }
    
}
