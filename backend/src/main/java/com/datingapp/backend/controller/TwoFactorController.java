package com.datingapp.backend.controller;

import com.datingapp.backend.dto.RecoveryCodesDTO;
import com.datingapp.backend.dto.TwoFactorCodeRequestDTO;
import com.datingapp.backend.dto.TwoFactorDisableRequestDTO;
import com.datingapp.backend.dto.TwoFactorSetupDTO;
import com.datingapp.backend.dto.TwoFactorStatusDTO;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.service.TwoFactorService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** The caller's own two-step verification; staff set theirs up while logging in (AuthenticationController). */
@RestController
@RequiredArgsConstructor
public class TwoFactorController {

    private final TwoFactorService twoFactor;

    @GetMapping("/api/two-factor")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<TwoFactorStatusDTO> status(@AuthenticationPrincipal CustomUserDetails principal){
        return ResponseEntity.ok(twoFactor.status(principal));
    }

    @PostMapping("/api/two-factor/setup")
    @PreAuthorize("hasRole('USER')")
    public ResponseEntity<TwoFactorSetupDTO> begin(@AuthenticationPrincipal CustomUserDetails principal){
        return ResponseEntity.ok(twoFactor.begin(principal));
    }

    @PostMapping("/api/two-factor/enable")
    @PreAuthorize("hasRole('USER')")
    public ResponseEntity<RecoveryCodesDTO> enable(@AuthenticationPrincipal CustomUserDetails principal, @Valid @RequestBody TwoFactorCodeRequestDTO request){
        return ResponseEntity.ok(new RecoveryCodesDTO(twoFactor.enable(principal, request.code())));
    }

    @PostMapping("/api/two-factor/disable")
    @PreAuthorize("hasRole('USER')")
    public ResponseEntity<Void> disable(@AuthenticationPrincipal CustomUserDetails principal, @Valid @RequestBody TwoFactorDisableRequestDTO request){
        twoFactor.disable(principal, request.password(), request.code());
        return ResponseEntity.noContent().build();
    }

    /** New recovery codes; the old ones stop working. */
    @PostMapping("/api/two-factor/recovery-codes")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<RecoveryCodesDTO> replaceRecoveryCodes(@AuthenticationPrincipal CustomUserDetails principal,
            @Valid @RequestBody TwoFactorCodeRequestDTO request){
        return ResponseEntity.ok(new RecoveryCodesDTO(twoFactor.replaceRecoveryCodes(principal, request.code())));
    }

    /** For somebody who lost the phone and the recovery codes. Ends their sessions; staff set it up again at the next login. */
    @DeleteMapping("/api/admin/two-factor/{accountType}/{id}")
    @PreAuthorize("hasRole('MANAGER')")
    public ResponseEntity<Void> reset(@AuthenticationPrincipal CustomUserDetails principal, @PathVariable Role accountType, @PathVariable Long id){
        twoFactor.reset(principal, accountType, id);
        return ResponseEntity.noContent().build();
    }
}
