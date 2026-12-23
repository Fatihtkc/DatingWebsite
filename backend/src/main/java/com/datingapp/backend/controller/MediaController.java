package com.datingapp.backend.controller;

import com.datingapp.backend.media.MediaUrls;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.service.FileStorageService;
import com.datingapp.backend.service.MediaAccessService;
import com.datingapp.backend.service.MediaAccessService.Access;

import lombok.RequiredArgsConstructor;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;

/**
 * Serves stored uploads (Phase 7, root issue F3) under the rules of {@link MediaAccessService}.
 *
 * The path is public at the security layer so that an {@code <img>} can load an approved photo without a token;
 * every decision is made here, with the account the bearer token names when one is sent. A refusal and a
 * missing file both answer 404 with no body.
 *
 * Caching: approved photos are {@code public, max-age=3600}. A photo rejected later stops being served here at
 * once and its file is deleted, but a copy a browser or proxy already holds can be shown for up to that hour.
 * Everything else is {@code private, no-store}. There is no CDN; if one is added, rejecting a photo must purge
 * its URL there (or the max-age must be cut), otherwise the CDN keeps serving it.
 */
@RestController
@RequiredArgsConstructor
public class MediaController {

    static final Duration PUBLIC_MAX_AGE = Duration.ofHours(1);

    private final MediaAccessService mediaAccessService;
    private final FileStorageService storage;

    @GetMapping("/uploads/{fileName}")
    @PreAuthorize("permitAll()")
    public ResponseEntity<Resource> serve(@PathVariable String fileName, @AuthenticationPrincipal CustomUserDetails viewer){

        if (!MediaUrls.isStoredFileName(fileName)){
            return notFound();
        }

        Access access = mediaAccessService.accessTo(fileName, viewer);
        if (access == Access.DENIED){
            return notFound();
        }

        Optional<Path> file = storage.locate(fileName);
        if (file.isEmpty()){
            return notFound();
        }

        CacheControl cache = access == Access.PUBLIC
            ? CacheControl.maxAge(PUBLIC_MAX_AGE).cachePublic()
            : CacheControl.noStore().cachePrivate();

        return ResponseEntity.ok()
            .contentType(fileName.endsWith(".png") ? MediaType.IMAGE_PNG : MediaType.IMAGE_JPEG)
            .cacheControl(cache)
            .header("X-Content-Type-Options", "nosniff")
            .header(HttpHeaders.CONTENT_DISPOSITION, "inline")
            .body(new FileSystemResource(file.get()));
    }

    private static ResponseEntity<Resource> notFound(){
        return ResponseEntity.status(HttpStatus.NOT_FOUND).cacheControl(CacheControl.noStore()).build();
    }
}
