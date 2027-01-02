package com.datingapp.backend.dto.user;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

import com.datingapp.backend.dto.ImageDTO;

@Data
@NoArgsConstructor
public class UserAdminDTO {

    private Long id;
    private String username;
    private String firstName;
    private String lastName;
    private String email;
    /** Output only (staff review ages). */
    private java.time.LocalDate birthDate;
    /** Output only. */
    private Integer age;

    private boolean approved;
    private boolean banned;
    /** V17: why, while banned. */
    private com.datingapp.backend.enums.BanReason banReason;
    private boolean confirmed;

    private int personalityScore;

    private List<ImageDTO> images;

}
