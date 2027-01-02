package com.datingapp.backend.service;

import com.datingapp.backend.enums.Role;

/** Browsers that completed a login of an account before (see SessionCookies.DEVICE). */
public interface KnownDeviceService {

    boolean isKnown(String deviceToken, Role type, Long id);

    /** Remembers this browser for the account and returns the token its cookie must hold (a new one when it had none). */
    String remember(String deviceToken, Role type, Long id);
}
