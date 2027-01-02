package com.datingapp.backend.service;

import java.util.List;

public interface DataExportService {

    /** {@code json}: everything the member gave or did; {@code files}: names of their stored photos, to go next to it. */
    record Export(byte[] json, List<String> files) {}

    /** 400 INVALID_PASSWORD when the password is wrong. */
    Export export(Long userId, String password);
}
