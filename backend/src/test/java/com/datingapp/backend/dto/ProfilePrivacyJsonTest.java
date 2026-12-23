package com.datingapp.backend.dto;

import com.datingapp.backend.dto.like.UserLikeDTO;
import com.datingapp.backend.dto.match.MatchDTO;
import com.datingapp.backend.dto.user.NearbyUserDTO;
import com.datingapp.backend.dto.user.PublicProfileDTO;
import com.datingapp.backend.dto.user.UserProfileDTO;
import com.datingapp.backend.mapper.ImageMapper;
import com.datingapp.backend.mapper.UserMapper;
import com.datingapp.backend.model.User;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 6a: no response another member receives may contain a date of birth, under any name; they get the age.
 * Checked on the serialised JSON, so a field added later cannot slip through unnoticed.
 */
class ProfilePrivacyJsonTest {

    private static final Clock FIXED = Clock.fixed(LocalDate.of(2026, 11, 23).atStartOfDay(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());

    // As Spring Boot configures it: dates as ISO text, not arrays.
    private final ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule())
        .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    private final UserMapper mapper = new UserMapper(Mockito.mock(ImageMapper.class), FIXED);

    @Test
    void membersSeeTheAgeNeverTheDateOfBirth() throws Exception {
        PublicProfileDTO profile = mapper.toPublicDTO(member(), List.of());

        JsonNode node = json.valueToTree(profile);
        assertThat(node.get("age").asInt()).isEqualTo(36);
        assertNoDateOfBirth(node);

        UserLikeDTO like = new UserLikeDTO();
        like.setLikedUser(profile);
        assertNoDateOfBirth(json.valueToTree(like));

        MatchDTO match = new MatchDTO();
        match.setUser(profile);
        assertNoDateOfBirth(json.valueToTree(match));

        assertNoDateOfBirth(json.valueToTree(new NearbyUserDTO()));
    }

    @Test
    void theOwnerAndStaffGetBoth() throws Exception {
        UserProfileDTO full = mapper.toDTO(member(), List.of());

        JsonNode node = json.valueToTree(full);
        assertThat(node.get("birthDate").asText()).isEqualTo("1990-05-17");
        assertThat(node.get("age").asInt()).isEqualTo(36);
    }

    @Test
    void theAgeIsComputedOnEveryRead(){
        UserMapper dayBefore = new UserMapper(Mockito.mock(ImageMapper.class),
            Clock.fixed(LocalDate.of(2027, 5, 16).atStartOfDay(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault()));
        UserMapper birthday = new UserMapper(Mockito.mock(ImageMapper.class),
            Clock.fixed(LocalDate.of(2027, 5, 17).atStartOfDay(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault()));

        assertThat(dayBefore.toPublicDTO(member(), List.of()).getAge()).isEqualTo(36);
        assertThat(birthday.toPublicDTO(member(), List.of()).getAge()).isEqualTo(37);
    }

    private static void assertNoDateOfBirth(JsonNode node){
        List<String> found = new java.util.ArrayList<>();
        collect(node, "", found);
        assertThat(found).as("date-of-birth fields in %s", node).isEmpty();
    }

    private static void collect(JsonNode node, String path, List<String> found){
        node.properties().forEach(entry -> {
            String name = entry.getKey().toLowerCase();
            if(name.contains("birth") || name.equals("dob")){
                found.add(path + entry.getKey());
            }
            if(entry.getValue().isObject()){
                collect(entry.getValue(), path + entry.getKey() + ".", found);
            }
        });
    }

    private static User member(){
        User user = new User();
        user.setId(5L);
        user.setUsername("member");
        user.setBirthDate(LocalDate.of(1990, 5, 17));
        return user;
    }
}
