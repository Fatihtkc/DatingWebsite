package com.datingapp.backend.service.impl;

import com.datingapp.backend.repository.UserPassRepository;
import com.datingapp.backend.model.User;
import com.datingapp.backend.model.UserLike;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LikeServiceImplTest {

    @Mock
    private UserLikeRepository userLikeRepository;

    @Mock
    private MatchRepository matchRepository;

    @Mock
    private UserPassRepository passRepository;

    @InjectMocks
    private LikeServiceImpl likeService;

    @Test
    void shouldRejectDeletingAnotherUsersLike() {
        when(userLikeRepository.findByIdAndLikerId(100L, 20L)).thenReturn(Optional.empty());

        assertThrows(AccessDeniedException.class, () -> likeService.removeLike(100L, 20L));

        verify(userLikeRepository, never()).delete(any());
        verify(matchRepository, never()).deleteBetween(anyLong(), anyLong());
    }

    @Test
    void deletingOwnLikeAlsoEndsTheMatch() {
        User liked = new User();
        liked.setId(31L);
        UserLike like = new UserLike();
        like.setLiked(liked);
        when(userLikeRepository.findByIdAndLikerId(100L, 20L)).thenReturn(Optional.of(like));

        likeService.removeLike(100L, 20L);

        verify(userLikeRepository).delete(like);
        verify(matchRepository).deleteBetween(20L, 31L);
    }
}
