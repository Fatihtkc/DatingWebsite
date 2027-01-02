package com.datingapp.backend.controller;

import com.datingapp.backend.security.SessionCookies;
import com.datingapp.backend.dto.CheckUserRequest;
import com.datingapp.backend.dto.JwtResponseDTO;
import com.datingapp.backend.dto.PasswordChangeRequestDTO;
import com.datingapp.backend.dto.user.DeleteAccountRequestDTO;
import com.datingapp.backend.dto.user.LocationUpdateDTO;
import com.datingapp.backend.dto.user.PublicProfileDTO;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.dto.user.UserCreateDTO;
import com.datingapp.backend.dto.user.UserProfileDTO;
import com.datingapp.backend.dto.user.UserUpdateDTO;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final SessionCookies sessionCookies;

    @GetMapping("/profile")
    @PreAuthorize("isAuthenticated() and hasRole('USER')")
    public ResponseEntity<UserProfileDTO> getMyProfile(@AuthenticationPrincipal CustomUserDetails principal){

        return ResponseEntity.ok(userService.getUserById(principal.getId()));
    }

    @GetMapping("/allprofiles")
    @PreAuthorize("hasRole('MANAGER') or hasRole('MODERATOR')")
    public ResponseEntity<Page<UserProfileDTO>> getAllUsers(@PageableDefault(page = 0, size = 20) Pageable pageable){

        return ResponseEntity.ok(userService.getAllUsers(pageable));
    }

    // Members only since Phase 6a (staff list everyone with /allprofiles). Approved, not banned, no block either
    // way, never the caller; age instead of the date of birth.
    @GetMapping("/profiles")
    @PreAuthorize("isAuthenticated() and hasRole('USER')")
    public ResponseEntity<Page<PublicProfileDTO>> getVisibleProfiles(@AuthenticationPrincipal CustomUserDetails principal, @PageableDefault(page = 0, size = 20) Pageable pageable){

        return ResponseEntity.ok(userService.getVisibleProfiles(principal.getId(), pageable));
    }

    /**
     * A member gets {@link PublicProfileDTO} (age, no date of birth) and 404 for anyone unapproved, banned or
     * blocked either way. Staff review accounts, so they get the full {@link UserProfileDTO} of any member.
     */
    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<PublicProfileDTO> getById(@AuthenticationPrincipal CustomUserDetails principal, @PathVariable Long id){
        if (principal.getRole() == Role.USER){
            return ResponseEntity.ok(userService.getUserById(id, principal.getId()));
        }
        return ResponseEntity.ok(userService.getUserById(id));
    }

    // GET /api/users/by-email/{email} was removed in Phase 4 (account enumeration, root issue S5); it now answers 404.

    /**
     * 200 when the address and the username are both free, 409 DUPLICATE_RESOURCE otherwise. S9 (2026-12-22): a
     * JSON body, so the address never appears in a URL; the old GET with a query string answers 400
     * (it now reaches GET /{id}, and "check-user" is no id).
     */
    @PostMapping("/check-user")
    @PreAuthorize("permitAll()") // public (Phase 10: every handler states its rule)
    public ResponseEntity<?> checkUser(@Valid @RequestBody CheckUserRequest request){

        userService.checkUser(request.getEmail(), request.getUsername());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/signup")
    @PreAuthorize("permitAll()") // public (Phase 10: every handler states its rule)
    public ResponseEntity<JwtResponseDTO> createUser(@RequestBody @Valid UserCreateDTO dto){
        
        return sessionCookies.signedIn(userService.createUser(dto));
    }

    @PutMapping("/profile/{id}")
    @PreAuthorize("#id == principal.id and hasRole('USER')")
    public ResponseEntity<UserProfileDTO> update(@PathVariable Long id, @RequestBody @Valid UserUpdateDTO user){
        return ResponseEntity.ok(userService.updateUser(id, user));
    }

    /**
     * Deletes the caller's account by anonymisation (Phase 8). Body {password}: wrong password 400
     * INVALID_PASSWORD; missing 400 VALIDATION_FAILED. 204 on success and for an account already deleted
     * (concurrent duplicates); later requests with the old token get 401, since the account is gone.
     */
    @DeleteMapping("/{id}")
    @PreAuthorize("#id == principal.id and hasRole('USER')")
    public ResponseEntity<Void> delete(@PathVariable Long id, @RequestBody @Valid DeleteAccountRequestDTO request){

        userService.deleteUser(id, request.getPassword());

        return ResponseEntity.noContent().build();

    }
    
    /**
     * Changes the caller's own password (Phase 5). Wrong current password: 400 INVALID_PASSWORD. Every other
     * session ends; the response carries a new token pair for this device (same shape as login).
     */
    @PutMapping("/me/password")
    @PreAuthorize("isAuthenticated() and hasRole('USER')")
    public ResponseEntity<JwtResponseDTO> changeMyPassword(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestBody @Valid PasswordChangeRequestDTO dto){

        return sessionCookies.signedIn(userService.changeOwnPassword(principal.getId(), dto.getOldPassword(), dto.getNewPassword()));
    }

    @PutMapping("/me/location")
    @PreAuthorize("isAuthenticated() and hasRole('USER')")
    public ResponseEntity<Void> updateMyLocation(
        @AuthenticationPrincipal CustomUserDetails principal,
        @RequestBody @Valid LocationUpdateDTO dto){

        userService.updateLocation(principal.getId(), dto.getLatitude(), dto.getLongitude());
        return ResponseEntity.noContent().build();
    }

}
