package com.datingapp.backend.service.impl;

import com.datingapp.backend.enums.StaffActionType;
import com.datingapp.backend.enums.MemberStatus;
import com.datingapp.backend.service.StaffActionLog;
import com.datingapp.backend.service.TwoFactorService;
import com.datingapp.backend.dto.PasswordChangeRequestDTO;
import com.datingapp.backend.dto.manager.ManagerCreateDTO;
import com.datingapp.backend.dto.manager.ManagerUpdateDTO;
import com.datingapp.backend.dto.moderator.ModeratorCreateDTO;
import com.datingapp.backend.dto.moderator.ModeratorUpdateDTO;
import com.datingapp.backend.dto.user.UserAdminDTO;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.exception.InvalidPasswordException;
import com.datingapp.backend.exception.ResourceNotFoundException;
import com.datingapp.backend.exception.UniqueConstraintViolationException;
import com.datingapp.backend.mapper.ManagerMapper;
import com.datingapp.backend.mapper.ModeratorMapper;
import com.datingapp.backend.mapper.UserMapper;
import com.datingapp.backend.model.Manager;
import com.datingapp.backend.model.Moderator;
import com.datingapp.backend.model.User;
import com.datingapp.backend.model.UserImage;
import com.datingapp.backend.repository.ManagerRepository;
import com.datingapp.backend.repository.ModeratorRepository;
import com.datingapp.backend.repository.UserRepository;
import com.datingapp.backend.service.FileStorageService;
import com.datingapp.backend.service.FileUploadResult;
import com.datingapp.backend.service.ManagerService;
import com.datingapp.backend.service.UserImageService;
import com.datingapp.backend.service.RefreshTokenService;
import com.datingapp.backend.service.FileDeletionService;
import com.datingapp.backend.service.AccountEmailService;
import com.datingapp.backend.security.EmailNormalizer;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class ManagerServiceImpl implements ManagerService {

    private final ModeratorRepository moderatorRepo;
    private final ManagerRepository managerRepo;
    private final UserRepository userRepo;
    private final PasswordEncoder passwordEncoder;
    private final ModeratorMapper moderatorMapper;
    private final ManagerMapper managerMapper;
    private final UserMapper userMapper;
    private final FileStorageService storage;
    private final FileDeletionService fileDeletionService;
    private final UserImageService userImageService;
    private final RefreshTokenService refreshTokenService;
    private final AccountEmailService accountEmailService;
    private final TwoFactorService twoFactorService;
    private final StaffActionLog staffActions;
    private final com.datingapp.backend.repository.TokenRepository tokenRepository;

    @Override
    @Transactional
    public ModeratorUpdateDTO hireModerator(ModeratorCreateDTO dto, MultipartFile file){

        // Across all three account tables (S3).
        dto.setEmail(EmailNormalizer.normalize(dto.getEmail()));

        if (accountEmailService.isInUse(dto.getEmail())){
            throw new UniqueConstraintViolationException("Email is already in use");
        }

        if (moderatorRepo.findByPhone(dto.getPhone()).isPresent()){
            throw new UniqueConstraintViolationException("Phone number is already in use");
        }

        Moderator moderator = moderatorMapper.toEntity(dto);

        moderator.setRole(Role.MODERATOR);
        moderator.setPassword(passwordEncoder.encode(dto.getPassword()));

        if (file != null && !file.isEmpty()){

            FileUploadResult result = storage.storeFile(file);

            moderator.setImageUrl(result.url()); // relative, like every other upload (Phase 7)
        }

        Moderator saved = moderatorRepo.save(moderator);
        accountEmailService.register(saved.getEmail(), Role.MODERATOR, saved.getId());
        staffActions.record(StaffActionType.HIRED, Role.MODERATOR, saved.getId());

        return moderatorMapper.toDTO(saved);
    }

    @Override
    @Transactional
    public void fireModerator(Long moderatorId){
        moderatorRepo.findById(moderatorId).ifPresent(moderator -> {
            scheduleReplacedPhoto(moderator.getImageUrl());
            staffActions.record(StaffActionType.REMOVED, Role.MODERATOR, moderatorId);
        });
        refreshTokenService.revokeAllForAccount(Role.MODERATOR, moderatorId);
        tokenRepository.deleteByAccount(Role.MODERATOR, moderatorId); // F12: no reset link outlives the account
        accountEmailService.release(Role.MODERATOR, moderatorId);
        twoFactorService.remove(Role.MODERATOR, moderatorId);
        moderatorRepo.deleteById(moderatorId);
    }

    @Override
    @Transactional
    public ModeratorUpdateDTO updateModerator(Long moderatorId, ModeratorUpdateDTO dto, MultipartFile file){

        Moderator existing = moderatorRepo.findById(moderatorId).orElseThrow(() -> new ResourceNotFoundException("Moderator not found"));

        dto.setEmail(EmailNormalizer.normalize(dto.getEmail()));

        if (accountEmailService.isInUseByAnotherAccount(dto.getEmail(), Role.MODERATOR, moderatorId)){
            throw new UniqueConstraintViolationException("Email is already in use");
        }

        boolean emailChanged = dto.getEmail() != null && !dto.getEmail().equals(existing.getEmail());

        // The e-mail is the token subject: changing it ends every session of this account.
        if (emailChanged){
            existing.incrementTokenVersion();
            refreshTokenService.revokeAllForAccount(Role.MODERATOR, moderatorId);
            tokenRepository.deleteByAccount(Role.MODERATOR, moderatorId); // a link mailed to the old address stops working
            accountEmailService.change(Role.MODERATOR, moderatorId, dto.getEmail());
        }

        Optional<Moderator> byPhone = moderatorRepo.findByPhone(dto.getPhone());

        if (byPhone.isPresent() && !byPhone.get().getId().equals(moderatorId)){
            throw new UniqueConstraintViolationException("Phone number is already in use");
        }

        moderatorMapper.updateEntity(dto, existing);

        if (file != null && !file.isEmpty()){

            FileUploadResult result = storage.storeFile(file);


            scheduleReplacedPhoto(existing.getImageUrl());
            existing.setImageUrl(result.url()); // relative (Phase 7)
        }

        Moderator saved = moderatorRepo.save(existing);
        staffActions.record(emailChanged ? StaffActionType.EMAIL_CHANGED : StaffActionType.UPDATED, Role.MODERATOR, moderatorId);

        return moderatorMapper.toDTO(saved);
    }

    @Override
    public Page<ModeratorUpdateDTO> listAllModerators(Pageable pageable){
        return moderatorRepo.findAll(pageable).map(moderatorMapper::toDTO);
    }

    @Override
    public ModeratorUpdateDTO getModeratorById(Long id){
        return moderatorMapper.toDTO(moderatorRepo.findById(id).orElseThrow(() -> new ResourceNotFoundException("Moderator not found with id: " + id)));
    }

    @Override
    @Transactional
    public void updatePasswordModerator(Long authenticatedUserId,PasswordChangeRequestDTO request){

        Optional<Moderator> optionalModerator = moderatorRepo.findById(authenticatedUserId);
        if (optionalModerator.isEmpty()){
            throw new ResourceNotFoundException("Moderator not found");
        }

        Moderator moderator = optionalModerator.get();

        if (!passwordEncoder.matches(request.getOldPassword(), moderator.getPassword())){
            throw new InvalidPasswordException("Old password is incorrect.");
        }

        String hashedNewPassword = passwordEncoder.encode(request.getNewPassword());
        moderator.setPassword(hashedNewPassword);
        moderator.incrementTokenVersion();
        moderatorRepo.save(moderator);
        refreshTokenService.revokeAllForAccount(Role.MODERATOR, moderator.getId());
    }

    @Override
    @Transactional
    public void updatePasswordManager(Long authenticatedUserId,PasswordChangeRequestDTO request){

        Optional<Manager> optionalManager = managerRepo.findById(authenticatedUserId);
        if (optionalManager.isEmpty()){
            throw new ResourceNotFoundException("Manager not found");
        }

        Manager manager = optionalManager.get();

        if (!passwordEncoder.matches(request.getOldPassword(), manager.getPassword())){
            throw new InvalidPasswordException(
                "Old password is incorrect");
        }

        String hashedNewPassword = passwordEncoder.encode(request.getNewPassword());
        manager.setPassword(hashedNewPassword);
        manager.incrementTokenVersion();
        managerRepo.save(manager);
        refreshTokenService.revokeAllForAccount(Role.MANAGER, manager.getId());
    }

    @Override
    @Transactional
    public ManagerUpdateDTO hireManager(ManagerCreateDTO dto, MultipartFile file){

        // Across all three account tables (S3).
        dto.setEmail(EmailNormalizer.normalize(dto.getEmail()));

        if (accountEmailService.isInUse(dto.getEmail())){
            throw new UniqueConstraintViolationException("Email is already in use");
        }

        if (managerRepo.findByPhone(dto.getPhone()).isPresent()){
            throw new UniqueConstraintViolationException("Phone number is already in use");
        }

        Manager manager = managerMapper.toEntity(dto);

        manager.setRole(Role.MANAGER);
        manager.setPassword(passwordEncoder.encode(dto.getPassword()));

        if (file != null && !file.isEmpty()){

            FileUploadResult result = storage.storeFile(file);

            manager.setImageUrl(result.url()); // relative, like every other upload (Phase 7)
        }

        Manager saved = managerRepo.save(manager);
        accountEmailService.register(saved.getEmail(), Role.MANAGER, saved.getId());
        staffActions.record(StaffActionType.HIRED, Role.MANAGER, saved.getId());

        return managerMapper.toDTO(saved);
    }

    @Override
    @Transactional
    public void fireManager(Long managerId){
        managerRepo.findById(managerId).ifPresent(manager -> {
            scheduleReplacedPhoto(manager.getImageUrl());
            staffActions.record(StaffActionType.REMOVED, Role.MANAGER, managerId);
        });
        refreshTokenService.revokeAllForAccount(Role.MANAGER, managerId);
        tokenRepository.deleteByAccount(Role.MANAGER, managerId); // F12: no reset link outlives the account
        accountEmailService.release(Role.MANAGER, managerId);
        twoFactorService.remove(Role.MANAGER, managerId);
        managerRepo.deleteById(managerId);
    }

    @Override
    @Transactional
    public ManagerUpdateDTO updateManager(Long managerId, ManagerUpdateDTO dto, MultipartFile file){

        Manager existing = managerRepo.findById(managerId).orElseThrow(() -> new ResourceNotFoundException("Manager not found"));

        dto.setEmail(EmailNormalizer.normalize(dto.getEmail()));

        if (accountEmailService.isInUseByAnotherAccount(dto.getEmail(), Role.MANAGER, managerId)){
            throw new UniqueConstraintViolationException("Email is already in use");
        }

        boolean emailChanged = dto.getEmail() != null && !dto.getEmail().equals(existing.getEmail());

        // The e-mail is the token subject: changing it ends every session of this account.
        if (emailChanged){
            existing.incrementTokenVersion();
            refreshTokenService.revokeAllForAccount(Role.MANAGER, managerId);
            tokenRepository.deleteByAccount(Role.MANAGER, managerId); // a link mailed to the old address stops working
            accountEmailService.change(Role.MANAGER, managerId, dto.getEmail());
        }

        Optional<Manager> byPhone = managerRepo.findByPhone(dto.getPhone());

        if (byPhone.isPresent() && !byPhone.get().getId().equals(managerId)){
            throw new UniqueConstraintViolationException("Phone number is already in use");
        }

        managerMapper.updateEntity(dto, existing);

        if (file != null && !file.isEmpty()){

            FileUploadResult result = storage.storeFile(file);


            scheduleReplacedPhoto(existing.getImageUrl());
            existing.setImageUrl(result.url()); // relative (Phase 7)
        }

        Manager saved = managerRepo.save(existing);
        staffActions.record(emailChanged ? StaffActionType.EMAIL_CHANGED : StaffActionType.UPDATED, Role.MANAGER, managerId);

        return managerMapper.toDTO(saved);
    }

    @Override
    public Page<ManagerUpdateDTO> listAllManagers(Pageable pageable){
        return managerRepo.findAll(pageable).map(managerMapper::toDTO);
    }

    @Override
    public ManagerUpdateDTO getManagerById(Long id){
        return managerMapper.toDTO(managerRepo.findById(id).orElseThrow(() -> new ResourceNotFoundException("Manager not found with id: " + id)));
    }

    @Override
    public Page<UserAdminDTO> searchUsers(String name, MemberStatus status, Pageable pageable){
        Boolean banned = status == null ? null : status == MemberStatus.BANNED;
        Boolean approved = status == null || status == MemberStatus.BANNED ? null : status == MemberStatus.APPROVED;
        Page<User> users = userRepo.searchByFullName(name, banned, approved, pageable);

        Map<Long, List<UserImage>> imagesByUserId = userImageService.loadApprovedImages(users.getContent());

        return users.map(user -> userMapper.toAdminDTO(user, imagesByUserId.getOrDefault(user.getId(), List.of())));
    }

    /** Queues an old staff photo for deletion (outbox, Phase 7); unrecognised or empty URLs are left alone. */
    private void scheduleReplacedPhoto(String imageUrl){
        if (com.datingapp.backend.media.MediaUrls.toRelative(imageUrl).isPresent()){
            fileDeletionService.schedule(java.util.List.of(imageUrl));
        }
    }
}
