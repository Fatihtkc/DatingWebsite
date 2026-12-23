package com.datingapp.backend.web;

import com.datingapp.backend.controller.LikeController;
import com.datingapp.backend.dto.like.UserLikeDTO;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.mapper.UserLikeMapper;
import com.datingapp.backend.model.UserLike;
import com.datingapp.backend.service.LikeService;
import com.datingapp.backend.support.SecuredWebMvcTest;
import com.datingapp.backend.support.WithMockAccount;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.data.domain.Page;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 6b (root issue S7): the likes rule now matches the real path, POST /api/likes/users/{id}/like, at
 * 30 per minute per account. Each test uses its own account e-mail, because USER buckets are keyed by it.
 */
@WebMvcTest(LikeController.class)
@SecuredWebMvcTest
class LikeRateLimitWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private LikeService likeService;

    @MockitoBean
    private UserLikeMapper userLikeMapper;

    @Test
    @WithMockAccount(id = 11, role = Role.USER, email = "liker-a@example.test")
    void the31stLikeWithinAMinuteIs429(){
        when(likeService.addLike(anyLong(), anyLong())).thenReturn(new UserLike());
        when(userLikeMapper.toDTO(any(UserLike.class))).thenReturn(new UserLikeDTO());

        for(int i = 0; i < 30; i++){
            perform(post("/api/likes/users/" + (100 + i) + "/like"), 201);
        }
        perform(post("/api/likes/users/200/like"), 429);

        verify(likeService, times(30)).addLike(anyLong(), anyLong());
    }

    @Test
    @WithMockAccount(id = 12, role = Role.USER, email = "liker-b@example.test")
    void readingAndRemovingLikesAreNotCountedAsLiking(){
        when(likeService.getLikesByLiker(anyLong(), any())).thenReturn(Page.empty());

        for(int i = 0; i < 35; i++){
            perform(get("/api/likes/mylikes"), 200);
        }
        for(int i = 0; i < 35; i++){
            perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/likes/" + (i + 1)), 204);
        }
    }

    @Test
    @WithMockAccount(id = 13, role = Role.USER, email = "liker-c@example.test")
    void anotherAccountHasItsOwnBucket(){
        // liker-a may be exhausted by now; liker-c is not affected.
        when(likeService.addLike(anyLong(), anyLong())).thenReturn(new UserLike());
        when(userLikeMapper.toDTO(any(UserLike.class))).thenReturn(new UserLikeDTO());

        perform(post("/api/likes/users/300/like"), 201);
    }

    private void perform(org.springframework.test.web.servlet.RequestBuilder request, int expected){
        try{
            mockMvc.perform(request).andExpect(status().is(expected));
        } catch (Exception e){
            throw new AssertionError(e);
        }
    }
}
