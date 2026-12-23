package com.datingapp.backend.service.impl;

import com.datingapp.backend.dto.complaint.ComplaintDTO;
import com.datingapp.backend.dto.user.UserAdminDTO;
import com.datingapp.backend.enums.Role;
import org.springframework.transaction.annotation.Transactional;
import com.datingapp.backend.exception.ResourceNotFoundException;
import com.datingapp.backend.mapper.ComplaintMapper;
import com.datingapp.backend.mapper.UserMapper;
import com.datingapp.backend.model.User;
import com.datingapp.backend.model.UserImage;
import com.datingapp.backend.repository.ComplaintRepository;
import com.datingapp.backend.repository.UserRepository;
import com.datingapp.backend.service.ModerationService;
import com.datingapp.backend.service.UserImageService;

import lombok.RequiredArgsConstructor;

import java.util.List;
import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;


@Service
@RequiredArgsConstructor
public class ModerationServiceImpl implements ModerationService {

    private final UserRepository userRepository;
    private final ComplaintRepository complaintRepository;
    private final UserMapper userMapper;
    private final com.datingapp.backend.service.ComplaintService complaintService;
    private final com.datingapp.backend.service.RefreshTokenService refreshTokenService; // the interface (A5)
    private final UserImageService userImageService;

    @Override
    public UserAdminDTO approveUser(Long userId){

        User user = userRepository.findById(userId).filter(found -> !found.isDeleted()).orElseThrow(() -> new ResourceNotFoundException("User not found"));
        user.setApproved(true);
        user.setBanned(false);

        return userMapper.toAdminDTO(userRepository.save(user));
    }

    @Override
    @Transactional
    public UserAdminDTO banUser(Long userId){

        User user = userRepository.findById(userId).filter(found -> !found.isDeleted()).orElseThrow(() -> new ResourceNotFoundException("User not found"));
        user.setBanned(true);
        // A ban ends every session at once: access tokens through the version, refresh tokens by revocation.
        user.incrementTokenVersion();
        refreshTokenService.revokeAllForAccount(Role.USER, user.getId());

        return userMapper.toAdminDTO(userRepository.save(user));
    }

    @Override
    public Page<UserAdminDTO> listPendingUsers(Pageable pageable){
        Page<User> users = userRepository.findByApprovedFalseAndDeletedAtIsNull(pageable);

        Map<Long, List<UserImage>> imagesByUserId = userImageService.loadApprovedImages(users.getContent());

        return users.map(user ->userMapper.toAdminDTO(user, imagesByUserId.getOrDefault(user.getId(), List.of())));
    }

    @Override
    public Page<ComplaintDTO> listAllComplaints(Pageable pageable){
        // One list for both paths (A4): the same rows, order and evidence as GET /api/complaints.
        return complaintService.getAllComplaints(pageable);
    }
    
}
