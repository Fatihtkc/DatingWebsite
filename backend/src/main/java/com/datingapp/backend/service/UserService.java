package com.datingapp.backend.service;

import com.datingapp.backend.dto.JwtResponseDTO;
import com.datingapp.backend.dto.user.UserCreateDTO;
import com.datingapp.backend.dto.user.PublicProfileDTO;
import com.datingapp.backend.dto.user.UserProfileDTO;
import com.datingapp.backend.dto.user.UserUpdateDTO;
import com.datingapp.backend.model.UserImage;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface UserService {
    Page<UserProfileDTO> getAllUsers(Pageable pageable);
    /** The full profile with the date of birth: for the owner and for staff. */
    UserProfileDTO getUserById(Long id);
    /** A member viewing a member (Phase 6a): visibility rule applies, age only; 404 when not visible. */
    PublicProfileDTO getUserById(Long id, Long requesterId);
    JwtResponseDTO createUser(UserCreateDTO dto);
    UserProfileDTO updateUser(Long id, UserUpdateDTO dto);
    /** Anonymises the account after checking its password (Phase 8, AccountDeletionService); idempotent. */
    void deleteUser(Long id, String password);
    /** Members the viewer may see (approved, not banned, no block either way), excluding the viewer. */
    Page<PublicProfileDTO> getVisibleProfiles(Long viewerId, Pageable pageable);
    boolean checkUser(String email, String username);
    /** Replaces the user's stored location, rounded to 3 decimal places. */
    void updateLocation(Long userId, double latitude, double longitude);
    /** Checks the current password, sets the new one, ends every session and returns tokens for this device. */
    JwtResponseDTO changeOwnPassword(Long id, String currentPassword, String newPassword);
    UserProfileDTO updateUserImages(Long id, List<UserImage> images);
}
