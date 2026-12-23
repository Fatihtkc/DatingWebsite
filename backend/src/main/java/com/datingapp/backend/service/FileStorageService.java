package com.datingapp.backend.service;

import java.util.List;

import org.springframework.core.io.Resource;
import org.springframework.web.multipart.MultipartFile;

import com.datingapp.backend.records.BatchUploadResult;

public interface FileStorageService{
    
    FileUploadResult storeFile(MultipartFile file);
    BatchUploadResult storeFiles(List<MultipartFile> files);
    Resource loadFileAsResource(String filename);
    boolean deleteFile(String fileUrl);

    /**
     * Stores a complaint's evidence image (Phase 7): validated and re-encoded like any upload, but NOT sent to
     * content moderation, so explicit evidence can still be reported. Only staff can ever read it.
     */
    FileUploadResult storeEvidenceFile(MultipartFile file);

    /**
     * Stores a chat photo (F8): validated and re-encoded like a member photo. With an automatic provider (aws) only
     * an image the check APPROVES is kept; anything else (rejected, "needs review", or the check unavailable) is
     * refused with ContentPolicyViolationException before a file is written. With the manual provider (the
     * default since 2026-12-21) it is not screened at all: no person reviews chat photos, and the recipient can
     * report one (it then reaches the moderators as a CHAT_PHOTO complaint). The result has no status then.
     */
    FileUploadResult storeMessageImage(MultipartFile file);
    /**
     * A copy of a stored upload under a new name, for complaint evidence (2026-12-21, chat photo reports): staff
     * can read it, and it stays when the conversation and its photo are deleted (a block, an account deletion).
     * 404 (ResourceNotFoundException) when the file is gone.
     */
    FileUploadResult copyAsEvidence(String fileUrl);

    /**
     * Deletes the file behind an /uploads/ URL for the deletion outbox (Phase 7). Returns normally when the file
     * is gone afterwards, including when it never existed or the URL does not name a file in the upload
     * folder (nothing to retry). Throws FileStorageException when the file exists but could not be deleted,
     * so the outbox retries.
     */
    void removeFile(String fileUrl);

    /** The file behind /uploads/{fileName} in the upload folder, or empty if there is none (Phase 7 media serving). */
    java.util.Optional<java.nio.file.Path> locate(String fileName);
}