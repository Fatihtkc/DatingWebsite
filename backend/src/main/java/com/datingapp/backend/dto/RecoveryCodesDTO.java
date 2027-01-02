package com.datingapp.backend.dto;

import java.util.List;

/** Shown once; only their hashes are stored. */
public record RecoveryCodesDTO(List<String> recoveryCodes){}
