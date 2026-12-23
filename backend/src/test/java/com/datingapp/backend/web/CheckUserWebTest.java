package com.datingapp.backend.web;

import com.datingapp.backend.controller.UserController;
import com.datingapp.backend.exception.UniqueConstraintViolationException;
import com.datingapp.backend.service.UserService;
import com.datingapp.backend.support.SecuredWebMvcTest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * S9 (2026-12-22): the signup availability check takes the address and the username in a JSON body, so the
 * address never appears in a URL (access logs, proxies, browser history). The old GET with a query string is
 * refused and never reaches the service.
 */
@WebMvcTest(UserController.class)
@SecuredWebMvcTest
class CheckUserWebTest {

    @Autowired private MockMvc mockMvc;
    @MockitoBean private UserService userService;

    @Test
    void theCheckTakesABodyAndIsPublic() throws Exception {
        mockMvc.perform(post("/api/users/check-user").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"ann@example.test\",\"username\":\"ann_1\"}"))
            .andExpect(status().isOk());

        verify(userService).checkUser("ann@example.test", "ann_1");
    }

    @Test
    void aTakenAddressIsAConflict() throws Exception {
        doThrow(new UniqueConstraintViolationException("This e-mail address is already in use."))
            .when(userService).checkUser("taken@example.test", "free_1");

        mockMvc.perform(post("/api/users/check-user").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"taken@example.test\",\"username\":\"free_1\"}"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"));
    }

    @Test
    void theOldQueryStringFormIsRefusedAndNeverReachesTheService() throws Exception {
        // GET now lands on GET /api/users/{id}, where "check-user" is not an id: 400 INVALID_REQUEST.
        mockMvc.perform(get("/api/users/check-user").param("email", "ann@example.test").param("username", "ann_1"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/users/check-user").param("email", "ann@example.test").param("username", "ann_1"))
            .andExpect(status().is4xxClientError());

        verifyNoInteractions(userService);
    }

    @Test
    void bothFieldsAreRequired() throws Exception {
        mockMvc.perform(post("/api/users/check-user").contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"ann@example.test\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
            .andExpect(jsonPath("$.fieldErrors.username").exists());

        verifyNoInteractions(userService);
    }
}
