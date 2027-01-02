package com.datingapp.backend.service.impl;

import com.datingapp.backend.service.BanAppealService;
import com.datingapp.backend.dto.user.MemberReviewDTO;
import com.datingapp.backend.dto.user.UserAdminDTO;
import com.datingapp.backend.enums.AccountDecisionType;
import com.datingapp.backend.enums.BanReason;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.exception.ResourceNotFoundException;
import com.datingapp.backend.mapper.UserMapper;
import com.datingapp.backend.model.AccountDecision;
import com.datingapp.backend.model.User;
import com.datingapp.backend.model.UserImage;
import com.datingapp.backend.repository.AccountDecisionRepository;
import com.datingapp.backend.repository.UserRepository;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.service.ModerationService;
import com.datingapp.backend.service.RefreshTokenService;
import com.datingapp.backend.service.StaffNames;
import com.datingapp.backend.service.UserImageService;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

@Service
@RequiredArgsConstructor
public class ModerationServiceImpl implements ModerationService {

    private final UserRepository userRepository;
    private final UserMapper userMapper;
    private final RefreshTokenService refreshTokenService;
    private final UserImageService userImageService;
    private final AccountDecisionRepository decisionRepository;
    private final StaffNames staffNames;
    private final BanAppealService appeals;
    private final Clock clock;

    @Override
    @Transactional
    public UserAdminDTO approveUser(Long userId, CustomUserDetails staff){

        User user = lock(userId);
        boolean banned = user.isBanned();
        if (banned){
            liftBan(user, staff);
        }
        if (!user.isApproved()){
            if (!banned){
                record(user, AccountDecisionType.APPROVED, null, staff);
            }
            user.setApprovedAt(LocalDateTime.now(clock));
            user.setApproved(true);
        }

        return userMapper.toAdminDTO(userRepository.save(user));
    }

    @Override
    @Transactional
    public void liftBan(Long userId, CustomUserDetails staff){

        User user = lock(userId);
        if (user.isBanned()){
            liftBan(user, staff);
            userRepository.save(user);
        }
    }

    private void liftBan(User user, CustomUserDetails staff){
        record(user, AccountDecisionType.BAN_LIFTED, null, staff);
        user.setBanned(false);
        user.setBanReason(null);
        appeals.banLifted(user.getId(), user.getEmail(), staff);
    }

    @Override
    @Transactional
    public UserAdminDTO banUser(Long userId, BanReason reason, CustomUserDetails staff){

        User user = lock(userId);
        if (!user.isBanned()){
            record(user, AccountDecisionType.BANNED, reason, staff);
            user.setBanned(true);
            user.setBanReason(reason);
            // A ban ends every session at once: access tokens through the version, refresh tokens by revocation.
            user.incrementTokenVersion();
            refreshTokenService.revokeAllForAccount(Role.USER, user.getId());
        }

        return userMapper.toAdminDTO(userRepository.save(user));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<UserAdminDTO> listPendingUsers(Pageable pageable){
        Page<User> users = userRepository.findByApprovedFalseAndDeletedAtIsNull(pageable);

        Map<Long, List<UserImage>> imagesByUserId = userImageService.loadApprovedImages(users.getContent());

        return users.map(user -> userMapper.toAdminDTO(user, imagesByUserId.getOrDefault(user.getId(), List.of())));
    }

    @Override
    @Transactional(readOnly = true)
    public MemberReviewDTO getMember(Long userId){

        User user = userRepository.findById(userId).filter(found -> !found.isDeleted()).orElseThrow(() -> new ResourceNotFoundException("User not found"));
        List<AccountDecision> decisions = decisionRepository.findTop50ByUserIdOrderByIdDesc(userId);
        Function<StaffNames.Key, com.datingapp.backend.dto.PhotoReviewDTO.Reviewer> names = staffNames.load(decisions.stream().map(ModerationServiceImpl::staffOf).toList());

        return new MemberReviewDTO(userMapper.toAdminDTO(user), decisions.stream()
            .map(d -> new MemberReviewDTO.Decision(d.getId(), d.getDecision(), d.getReason(), names.apply(staffOf(d)), d.getDecidedAt()))
            .toList());
    }

    private static StaffNames.Key staffOf(AccountDecision decision){
        return new StaffNames.Key(decision.getReviewerType(), decision.getReviewerId());
    }

    /** Locked until commit, so two decisions about one member run one after the other. */
    private User lock(Long userId){
        return userRepository.findByIdForUpdate(userId).filter(found -> !found.isDeleted()).orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private void record(User user, AccountDecisionType type, BanReason reason, CustomUserDetails staff){
        AccountDecision decision = new AccountDecision();
        decision.setUserId(user.getId());
        decision.setDecision(type);
        decision.setReason(reason);
        decision.setReviewerType(staff.getRole());
        decision.setReviewerId(staff.getId());
        decision.setDecidedAt(LocalDateTime.now(clock));
        decisionRepository.save(decision);
    }
}
