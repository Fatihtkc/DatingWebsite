package com.datingapp.backend.web;

import com.datingapp.backend.controller.MediaController;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.service.FileStorageService;
import com.datingapp.backend.service.MediaAccessService;
import com.datingapp.backend.service.MediaAccessService.Access;
import com.datingapp.backend.support.SecuredWebMvcTest;
import com.datingapp.backend.support.WithMockAccount;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 7 (F3): /uploads/{name} is reachable without a token at the security layer; the controller serves
 * by MediaAccessService's decision with the agreed cache headers, and answers every refusal like a missing file.
 */
@WebMvcTest(MediaController.class)
@SecuredWebMvcTest
class MediaControllerWebTest {

    private static final String NAME = "3f2b8c1e-9d4a-4b6e-8f10-2a3b4c5d6e7f.jpg";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MediaAccessService mediaAccessService;

    @MockitoBean
    private FileStorageService storage;

    @TempDir
    Path folder;

    private Path file;

    @BeforeEach
    void storedFile() throws Exception {
        file = Files.write(folder.resolve(NAME), new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1, 2, 3});
        when(storage.locate(NAME)).thenReturn(Optional.of(file));
    }

    @Test
    void anApprovedPhotoIsServedToAnonymousVisitorsWithAOneHourPublicCache() throws Exception {
        when(mediaAccessService.accessTo(eq(NAME), isNull())).thenReturn(Access.PUBLIC);

        mockMvc.perform(get("/uploads/" + NAME))
            .andExpect(status().isOk())
            .andExpect(header().string("Content-Type", "image/jpeg"))
            .andExpect(header().string("Cache-Control", "max-age=3600, public"))
            .andExpect(header().string("X-Content-Type-Options", "nosniff"))
            .andExpect(content().bytes(Files.readAllBytes(file)));
    }

    @Test
    @WithMockAccount(id = 5, role = Role.USER, email = "owner-media@example.test")
    void aPrivatePhotoIsNeverStoredByCaches() throws Exception {
        when(mediaAccessService.accessTo(eq(NAME), any())).thenReturn(Access.PRIVATE);

        mockMvc.perform(get("/uploads/" + NAME))
            .andExpect(status().isOk())
            .andExpect(header().string("Cache-Control", "no-store, private"));
    }

    @Test
    void aRefusalLooksExactlyLikeAMissingFile() throws Exception {
        when(mediaAccessService.accessTo(eq(NAME), isNull())).thenReturn(Access.DENIED);
        String refused = mockMvc.perform(get("/uploads/" + NAME))
            .andExpect(status().isNotFound())
            .andReturn().getResponse().getContentAsString();

        String missingName = "00000000-0000-4000-8000-000000000000.png";
        when(mediaAccessService.accessTo(eq(missingName), isNull())).thenReturn(Access.PUBLIC);
        when(storage.locate(missingName)).thenReturn(Optional.empty());
        String missing = mockMvc.perform(get("/uploads/" + missingName))
            .andExpect(status().isNotFound())
            .andReturn().getResponse().getContentAsString();

        org.assertj.core.api.Assertions.assertThat(refused).isEqualTo(missing).isEmpty();
    }

    @Test
    void namesThatAreNotStoredUploadsNeverReachTheServices() throws Exception {
        for(String name : new String[]{"application.properties", "x.gif", NAME.toUpperCase()}){
            mockMvc.perform(get("/uploads/" + name)).andExpect(status().isNotFound());
        }
        // Traversal attempts are refused even earlier, by Spring Security's StrictHttpFirewall (400); what matters
        // is that they are client errors that never reach the access check or the disk.
        for(String name : new String[]{"..", "%2e%2e", "..%2Fapplication.properties", "%2e%2e%2f" + NAME}){
            mockMvc.perform(get("/uploads/" + name)).andExpect(status().is4xxClientError());
        }

        verifyNoInteractions(mediaAccessService);
        org.mockito.Mockito.verify(storage, org.mockito.Mockito.never()).locate(anyString());
    }

    @Test
    void onlyGetIsOpen() throws Exception {
        // Anything but GET under /uploads is not public, and no handler exists for it.
        mockMvc.perform(delete("/uploads/" + NAME)).andExpect(status().isUnauthorized());
    }
}
