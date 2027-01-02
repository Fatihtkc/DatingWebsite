package com.datingapp.backend.controller;

import com.datingapp.backend.dto.user.DeleteAccountRequestDTO;
import com.datingapp.backend.media.MediaUrls;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.service.DataExportService;
import com.datingapp.backend.service.DataExportService.Export;
import com.datingapp.backend.service.FileStorageService;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpHeaders;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@RestController
@RequiredArgsConstructor
public class DataExportController {

    private final DataExportService exportService;
    private final FileStorageService storage;

    /**
     * A ZIP with data.json and the caller's own photos. The password is asked again, as for deleting the account: an
     * open session alone must not hand out everything. Written straight to the response, one file at a time.
     */
    @PostMapping("/api/users/me/export")
    @PreAuthorize("hasRole('USER')")
    public void export(@AuthenticationPrincipal CustomUserDetails principal, @Valid @RequestBody DeleteAccountRequestDTO request,
            HttpServletResponse response) throws IOException {

        Export export = exportService.export(principal.getId(), request.getPassword());

        response.setContentType("application/zip");
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"soulm-data.zip\"");
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        try (ZipOutputStream zip = new ZipOutputStream(response.getOutputStream())){
            zip.putNextEntry(new ZipEntry("data.json"));
            zip.write(export.json());
            zip.setLevel(Deflater.NO_COMPRESSION); // the photos are compressed already
            for (String name : export.files()){
                Optional<Path> file = MediaUrls.isStoredFileName(name) ? storage.locate(name) : Optional.empty();
                if (file.isPresent()){
                    zip.putNextEntry(new ZipEntry("photos/" + name));
                    Files.copy(file.get(), zip);
                }
            }
        }
    }
}
