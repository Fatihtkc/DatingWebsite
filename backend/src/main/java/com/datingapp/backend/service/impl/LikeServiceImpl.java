package com.datingapp.backend.service.impl;

import com.datingapp.backend.repository.UserPassRepository;
import com.datingapp.backend.dto.like.UserLikeDTO;
import com.datingapp.backend.enums.NotificationType;
import com.datingapp.backend.exception.ConflictException;
import com.datingapp.backend.exception.ResourceNotFoundException;
import com.datingapp.backend.mapper.UserLikeMapper;
import com.datingapp.backend.model.User;
import com.datingapp.backend.model.UserImage;
import com.datingapp.backend.model.UserLike;
import com.datingapp.backend.repository.MatchRepository;
import com.datingapp.backend.repository.UserLikeRepository;
import com.datingapp.backend.repository.UserRepository;
import com.datingapp.backend.service.LikeService;
import com.datingapp.backend.service.MemberVisibilityService;
import com.datingapp.backend.service.NotificationService;
import com.datingapp.backend.service.UserBlockService;
import com.datingapp.backend.service.UserImageService;

import lombok.RequiredArgsConstructor;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class LikeServiceImpl implements LikeService {

    private final UserLikeRepository likeRepository;
    private final MatchRepository matchRepository;
    private final UserRepository userRepository;
    private final UserPassRepository passRepository;
    private final UserLikeMapper userLikeMapper;
    private final UserBlockService userBlockService;
    private final NotificationService notificationService;
    private final UserImageService userImageService;
    private final MemberVisibilityService memberVisibilityService;

    @Override
    @Transactional(readOnly = true)
    public Page<UserLikeDTO> getLikesByLiker(Long likerId, Pageable pageable){

        // Phase 6a: likes of people who were since banned, unapproved or blocked are hidden, not deleted.
        Page<UserLike> likes = likeRepository.findVisibleByLikerId(likerId, pageable);

        List<User> likedUsers = likes.getContent().stream().map(UserLike::getLiked).toList();

        Map<Long, List<UserImage>> imagesByUserId = userImageService.loadApprovedImages(likedUsers);

        return likes.map(like -> userLikeMapper.toDTO(like, imagesByUserId.getOrDefault(like.getLiked().getId(), List.of())));
    }

    @Override
    @Transactional 
    public UserLike addLike(Long likerId, Long likedId){

        if ((Objects.equals(likerId, likedId)) || (userBlockService.isBlockedBetween(likerId, likedId))){
            throw new AccessDeniedException("You cannot like this user.");
        }

        User liker = userRepository.findById(likerId).orElseThrow(() -> new ResourceNotFoundException("Liker user not found"));
        // Phase 6a: only someone the liker may see (approved, not banned); otherwise 404 like a missing id.
        User liked = memberVisibilityService.requireVisible(likedId, likerId);
        if (likeRepository.findByLikerIdAndLikedId(likerId, likedId).isPresent()){
            throw new ConflictException("User already liked");
        }

        UserLike like = new UserLike();
        like.setLiker(liker);
        like.setLiked(liked);
        like.setLikedAt(LocalDateTime.now());

        try{
            UserLike savedLike = likeRepository.save(like);
            passRepository.delete(likerId, likedId); // they changed their mind about an earlier pass

            notificationService.notify(liked, NotificationType.NEW_LIKE, savedLike.getId(), "New Like! 💕", "Someone likes you!", true);
         
            return savedLike;

        } catch(DataIntegrityViolationException ex){
            throw new ConflictException("User already liked");
        }
    }

    @Override
    @Transactional 
    public void removeLike(Long likeId, Long likerId){

        UserLike like = likeRepository.findByIdAndLikerId(likeId, likerId).orElseThrow(() -> new AccessDeniedException("You cannot delete this like."));

        Long likedId = like.getLiked().getId();

        likeRepository.delete(like);

        // Phase 9 (root F7): the like is what the match rests on, so taking it back ends the match. The other
        // member's like stays, but one like alone cannot make a match. The conversation stays, read-only.
        matchRepository.deleteBetween(likerId, likedId);
    }
}
