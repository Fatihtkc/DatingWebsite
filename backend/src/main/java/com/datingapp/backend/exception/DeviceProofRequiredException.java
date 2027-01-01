package com.datingapp.backend.exception;

/**
 * Binding this FCM token to the account needs proof that the caller's browser holds it (V13): 428
 * DEVICE_PROOF_REQUIRED. The client asks for a code (POST /api/notifications/fcm-token/challenge), receives it by
 * push in that browser and sends it back with the token. Also for a wrong, used or expired code.
 */
public class DeviceProofRequiredException extends RuntimeException {

    public DeviceProofRequiredException(){
        super("Confirm this device to receive notifications here.");
    }
}
