package com.datingapp.backend.service;

import com.datingapp.backend.dto.TwoFactorSetupDTO;
import com.datingapp.backend.dto.TwoFactorStatusDTO;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.security.CustomUserDetails;

import java.util.List;

/** Two-step verification with an authenticator app and one-time recovery codes: mandatory for staff, optional for members. */
public interface TwoFactorService {

    boolean isEnabled(Role type, Long id);

    TwoFactorStatusDTO status(CustomUserDetails account);

    /** A new key that does nothing until {@link #enable} confirms it. 409 when two-step verification is on already. */
    TwoFactorSetupDTO begin(CustomUserDetails account);

    /** Turns it on with a code of the key from {@link #begin} and returns the recovery codes. */
    List<String> enable(CustomUserDetails account, String code);

    /** Throws INVALID_CODE unless this is a current code not used before, or an unused recovery code (which it uses up). */
    void check(CustomUserDetails account, String code);

    List<String> replaceRecoveryCodes(CustomUserDetails account, String code);

    /** Members only. */
    void disable(CustomUserDetails account, String password, String code);

    /** Removes everything about the account's two-step verification: the account is gone, or a manager helps somebody who lost both. */
    void remove(Role type, Long id);

    /** A manager resets somebody else's. */
    void reset(CustomUserDetails manager, Role type, Long id);
}
