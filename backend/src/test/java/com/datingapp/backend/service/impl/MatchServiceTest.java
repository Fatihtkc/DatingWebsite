package com.datingapp.backend.service.impl;

import com.datingapp.backend.repository.UserPassRepository;
import com.datingapp.backend.model.Match;
import com.datingapp.backend.model.User;
import com.datingapp.backend.repository.MatchRepository;
import com.datingapp.backend.repository.UserLikeRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MatchServiceTest {

    @Mock
    private MatchRepository matchRepository;

    @Mock
    private UserPassRepository passRepository;

    @Mock
    private UserLikeRepository likeRepository;

    @InjectMocks
    private MatchServiceImpl matchService;

    @Test
    void shouldNotDeleteMatchWithoutOwnership() {
        when(matchRepository.findById(100L)).thenReturn(Optional.of(match(100L, 3L, 7L)));

        assertThrows(AccessDeniedException.class, () -> matchService.deleteMatch(100L, 20L));

        verify(matchRepository, never()).deleteBetween(anyLong(), anyLong());
        verify(likeRepository, never()).deleteBetween(anyLong(), anyLong());
    }

    @Test
    void anUnknownMatchIsRefusedTheSameWay() {
        when(matchRepository.findById(100L)).thenReturn(Optional.empty());

        assertThrows(AccessDeniedException.class, () -> matchService.deleteMatch(100L, 3L));
    }

    @Test
    void unmatchingRemovesTheMatchAndBothLikes() {
        when(matchRepository.findById(100L)).thenReturn(Optional.of(match(100L, 3L, 7L)));

        matchService.deleteMatch(100L, 7L);

        verify(matchRepository).deleteBetween(3L, 7L);
        verify(likeRepository).deleteBetween(3L, 7L);
    }

    private static Match match(Long id, Long user1Id, Long user2Id){
        Match match = new Match();
        match.setId(id);
        match.setUser1(user(user1Id));
        match.setUser2(user(user2Id));
        return match;
    }

    private static User user(Long id){
        User user = new User();
        user.setId(id);
        return user;
    }
}
