package com.datingapp.backend.service.impl;

import com.datingapp.backend.enums.ModerationStatus;
import com.datingapp.backend.exception.ContentPolicyViolationException;
import com.datingapp.backend.exception.ResourceNotFoundException;
import com.datingapp.backend.service.FileUploadResult;
import com.datingapp.backend.service.ImageModerationService;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 2026-12-21: how stored photos depend on the moderation provider. Real files in a temporary folder; the
 * moderation service is a mock (no AWS).
 */
class FileStorageModerationTest {

    @TempDir Path folder;

    private final ImageModerationService moderation = mock(ImageModerationService.class);

    @Test
    void withTheManualProviderAChatPhotoIsStoredWithoutScreening() throws Exception {
        when(moderation.isAutomatic()).thenReturn(false);
        FileStorageServiceImpl storage = new FileStorageServiceImpl(folder.toString(), moderation);

        FileUploadResult result = storage.storeMessageImage(png("chat.png"));

        verify(moderation, never()).moderate(any());
        assertThat(result.moderationStatus()).isNull();
        assertThat(Files.exists(fileOf(result.url()))).isTrue();
    }

    @Test
    void withTheAwsProviderOnlyAnApprovedChatPhotoIsKept() throws Exception {
        when(moderation.isAutomatic()).thenReturn(true);
        FileStorageServiceImpl storage = new FileStorageServiceImpl(folder.toString(), moderation);

        when(moderation.moderate(any())).thenReturn(ModerationStatus.PENDING);
        assertThatThrownBy(() -> storage.storeMessageImage(png("pending.png"))).isInstanceOf(ContentPolicyViolationException.class);
        when(moderation.moderate(any())).thenReturn(ModerationStatus.REJECTED);
        assertThatThrownBy(() -> storage.storeMessageImage(png("rejected.png"))).isInstanceOf(ContentPolicyViolationException.class);
        try (var files = Files.list(folder)){
            assertThat(files).as("nothing written for a refused photo").isEmpty();
        }

        when(moderation.moderate(any())).thenReturn(ModerationStatus.APPROVED);
        FileUploadResult approved = storage.storeMessageImage(png("approved.png"));
        assertThat(approved.moderationStatus()).isEqualTo(ModerationStatus.APPROVED);
        assertThat(Files.exists(fileOf(approved.url()))).isTrue();
    }

    @Test
    void withTheManualProviderAMemberPhotoIsStoredPending() throws Exception {
        when(moderation.isAutomatic()).thenReturn(false);
        when(moderation.moderate(any())).thenReturn(ModerationStatus.PENDING);
        FileStorageServiceImpl storage = new FileStorageServiceImpl(folder.toString(), moderation);

        FileUploadResult result = storage.storeFile(png("profile.png"));

        assertThat(result.moderationStatus()).isEqualTo(ModerationStatus.PENDING);
        assertThat(Files.exists(fileOf(result.url()))).isTrue();
    }

    @Test
    void evidenceIsACopyUnderANewNameThatOutlivesTheOriginal() throws Exception {
        when(moderation.isAutomatic()).thenReturn(false);
        FileStorageServiceImpl storage = new FileStorageServiceImpl(folder.toString(), moderation);
        String original = storage.storeMessageImage(png("chat.png")).url();

        String copy = storage.copyAsEvidence(original).url();

        assertThat(copy).isNotEqualTo(original).startsWith("/uploads/").endsWith(".png");
        assertThat(Files.readAllBytes(fileOf(copy))).isEqualTo(Files.readAllBytes(fileOf(original)));
        storage.removeFile(original);
        assertThat(Files.exists(fileOf(copy))).isTrue();
    }

    @Test
    void aMissingPhotoCannotBeCopied(){
        FileStorageServiceImpl storage = new FileStorageServiceImpl(folder.toString(), moderation);

        assertThatThrownBy(() -> storage.copyAsEvidence("/uploads/00000000-0000-4000-8000-000000000000.png"))
            .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> storage.copyAsEvidence("/uploads/../secret.png"))
            .isInstanceOf(ResourceNotFoundException.class);
    }

    private Path fileOf(String url){
        return folder.resolve(url.substring("/uploads/".length()));
    }

    /** A synthetic 64x64 PNG (a flat colour, no person). */
    private static MockMultipartFile png(String name) throws Exception {
        BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < 64; x++){
            for (int y = 0; y < 64; y++){
                image.setRGB(x, y, 0x3A7BD5);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return new MockMultipartFile("image", name, "image/png", out.toByteArray());
    }
}
