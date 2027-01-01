package com.datingapp.backend.service;

import com.datingapp.backend.dto.complaint.ComplaintCreateDTO;
import com.datingapp.backend.dto.complaint.ComplaintDTO;
import com.datingapp.backend.dto.ImageDTO;
import com.datingapp.backend.enums.ComplaintStatus;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.exception.FieldValidationException;
import com.datingapp.backend.exception.ResourceNotFoundException;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.support.MySqlIntegrationTest;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.multipart.MultipartFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F11 against MySQL with real commits: nobody reports themselves, deleted members cannot be reported, every
 * evidence image reaches staff (it used to be none), complaints are resolved (once, by whom, with a note) and
 * listed by status with right counts, complaints from before V10 and with a missing member row still show, both
 * staff paths list the same rows, and deleting a complaint hands its files to the outbox.
 */
@MySqlIntegrationTest
class ComplaintIT {

    private static final String PREFIX = "f11_";

    @Autowired private ComplaintService complaintService;
    @Autowired private ModerationService moderationService;
    @Autowired private JdbcTemplate jdbc;

    @MockitoBean private FileStorageService fileStorage;

    private final AtomicInteger files = new AtomicInteger();
    private String suffix;
    private long ann;
    private long bob;

    @BeforeEach
    void createMembers(){
        removeTestData();
        suffix = UUID.randomUUID().toString().substring(0, 8);
        ann = insertUser("ann");
        bob = insertUser("bob");
        when(fileStorage.storeEvidenceFile(any())).thenAnswer(call -> new FileUploadResult(
            "/uploads/f11" + UUID.randomUUID().toString().substring(3) + "-" + files.incrementAndGet() + ".jpg", null));
    }

    @AfterEach
    void removeTestData(){
        // complaint_images has no ON DELETE CASCADE (the application removes them through JPA): children first.
        jdbc.update("DELETE ci FROM complaint_images ci JOIN complaints c ON c.id = ci.complaint_id WHERE c.reason LIKE 'f11:%'");
        jdbc.update("DELETE FROM complaints WHERE reason LIKE 'f11:%'");
        jdbc.update("DELETE FROM file_deletions WHERE file_url LIKE '/uploads/f11%'");
        jdbc.update("DELETE FROM users WHERE username LIKE 'f11\\_%'");
    }

    @Test
    void everyEvidenceImageReachesStaffInUploadOrder(){
        ComplaintDTO created = complaintService.createComplaint(ann, report(bob), List.of(photo(), photo(), photo()));

        List<String> stored = jdbc.queryForList("SELECT image_url FROM complaint_images WHERE complaint_id = ? ORDER BY id", String.class, created.getId());
        assertThat(stored).hasSize(3);
        assertThat(created.getImages()).extracting(ImageDTO::getImageUrl).containsExactlyElementsOf(stored);
        assertThat(complaintService.getComplaint(created.getId()).getImages()).extracting(ImageDTO::getImageUrl).containsExactlyElementsOf(stored);
        assertThat(listed(null)).filteredOn(c -> c.getId().equals(created.getId())).singleElement()
            .satisfies(c -> assertThat(c.getImages()).hasSize(3));
        assertThat(created.getStatus()).isEqualTo(ComplaintStatus.OPEN);
    }

    @Test
    void thePartiesCarryTheirRealModerationFlags(){
        jdbc.update("UPDATE users SET banned = b'1' WHERE id = ?", bob);

        ComplaintDTO created = complaintService.createComplaint(ann, report(bob), null);

        assertThat(created.getComplainant().isApproved()).isTrue();
        assertThat(created.getComplainant().isBanned()).isFalse();
        assertThat(created.getComplained().isApproved()).as("was always false before").isTrue();
        assertThat(created.getComplained().isBanned()).isTrue();
    }

    @Test
    void nobodyReportsThemselvesAndNothingIsStored(){
        assertThatThrownBy(() -> complaintService.createComplaint(ann, report(ann), List.of(photo())))
            .isInstanceOf(FieldValidationException.class)
            .extracting(e -> ((FieldValidationException) e).getField()).isEqualTo("complainedId");

        verify(fileStorage, never()).storeEvidenceFile(any());
        assertThat(count("complaints WHERE complainant_id = ?", ann)).isZero();
    }

    @Test
    void aDeletedMemberCannotBeReported(){
        jdbc.update("UPDATE users SET deleted_at = NOW(6) WHERE id = ?", bob);

        assertThatThrownBy(() -> complaintService.createComplaint(ann, report(bob), null)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void resolvingRecordsWhoAndWhenOnceAndKeepsTheEvidence(){
        ComplaintDTO created = complaintService.createComplaint(ann, report(bob), List.of(photo()));
        CustomUserDetails moderator = new CustomUserDetails(ann, "mod@example.test", "x", Role.MODERATOR, false); // same id as a member

        ComplaintDTO resolved = complaintService.resolveComplaint(created.getId(), moderator, "  warned the member  ");

        assertThat(resolved.getStatus()).isEqualTo(ComplaintStatus.RESOLVED);
        assertThat(resolved.getResolvedByType()).isEqualTo(Role.MODERATOR);
        assertThat(resolved.getResolvedById()).isEqualTo(ann);
        assertThat(resolved.getResolvedAt()).isNotNull();
        assertThat(resolved.getResolutionNote()).isEqualTo("warned the member");
        assertThat(resolved.getImages()).hasSize(1);

        CustomUserDetails other = new CustomUserDetails(999L, "mod2@example.test", "x", Role.MODERATOR, false);
        ComplaintDTO again = complaintService.resolveComplaint(created.getId(), other, "second opinion");
        assertThat(again.getResolvedById()).as("the first resolution stays").isEqualTo(ann);
        assertThat(again.getResolutionNote()).isEqualTo("warned the member");

        assertThatThrownBy(() -> complaintService.resolveComplaint(Long.MAX_VALUE, moderator, null)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void theListFiltersByStatusWithMatchingCounts(){
        ComplaintDTO open = complaintService.createComplaint(ann, report(bob), null);
        ComplaintDTO done = complaintService.createComplaint(bob, report(ann), null);
        complaintService.resolveComplaint(done.getId(), new CustomUserDetails(1L, "m@example.test", "x", Role.MODERATOR, false), null);

        assertThat(listed(ComplaintStatus.OPEN)).extracting(ComplaintDTO::getId).contains(open.getId()).doesNotContain(done.getId());
        assertThat(listed(ComplaintStatus.RESOLVED)).extracting(ComplaintDTO::getId).contains(done.getId()).doesNotContain(open.getId());

        Page<ComplaintDTO> onePerPage = complaintService.getComplaints(ComplaintStatus.OPEN, PageRequest.of(0, 1));
        assertThat(onePerPage.getTotalElements()).isEqualTo(count("complaints WHERE status = 'OPEN'"));
    }

    @Test
    void aComplaintWhoseMemberRowIsGoneIsStillListedAndCounted(){
        // As V2's ON DELETE SET NULL left them before tombstones.
        long orphan = insert("INSERT INTO complaints (complainant_id, complained_id, reason, complaint_date) VALUES (NULL, ?, 'f11: orphan', NOW(6))", bob);

        Page<ComplaintDTO> all = complaintService.getComplaints(null, PageRequest.of(0, 50));
        assertThat(all.getContent()).extracting(ComplaintDTO::getId).contains(orphan);
        assertThat(all.getTotalElements()).isEqualTo(count("complaints"));
        ComplaintDTO dto = complaintService.getComplaint(orphan);
        assertThat(dto.getComplainant()).isNull();
        assertThat(dto.getComplained().getId()).isEqualTo(bob);
        assertThat(dto.getStatus()).isEqualTo(ComplaintStatus.OPEN);
    }

    @Test
    void bothStaffPathsListTheSameComplaints(){
        complaintService.createComplaint(ann, report(bob), List.of(photo()));

        List<Long> viaComplaints = complaintService.getAllComplaints(PageRequest.of(0, 50)).getContent().stream().map(ComplaintDTO::getId).toList();
        List<Long> viaModeration = moderationService.listAllComplaints(PageRequest.of(0, 50)).getContent().stream().map(ComplaintDTO::getId).toList();
        assertThat(viaModeration).isEqualTo(viaComplaints);
    }

    @Test
    void deletingAComplaintHandsItsEvidenceToTheOutbox(){
        ComplaintDTO created = complaintService.createComplaint(ann, report(bob), List.of(photo(), photo()));
        List<String> stored = jdbc.queryForList("SELECT image_url FROM complaint_images WHERE complaint_id = ?", String.class, created.getId());

        complaintService.deleteComplaint(created.getId());

        assertThat(count("complaints WHERE id = ?", created.getId())).isZero();
        for (String url : stored){
            verify(fileStorage, timeout(5000)).removeFile(url);
        }
    }

    // ---------------------------------------------------------------- helpers

    private List<ComplaintDTO> listed(ComplaintStatus status){
        return complaintService.getComplaints(status, PageRequest.of(0, 50)).getContent();
    }

    private static ComplaintCreateDTO report(long complainedId){
        ComplaintCreateDTO dto = new ComplaintCreateDTO();
        dto.setComplainedId(complainedId);
        dto.setReason("f11: rude messages and spam");
        return dto;
    }

    private static MultipartFile photo(){
        return new MockMultipartFile("images", "evidence.jpg", "image/jpeg", new byte[]{1, 2, 3});
    }

    private long insertUser(String who){
        String username = PREFIX + who + "_" + suffix;
        return insert("INSERT INTO users (birth_date, username, email, password, first_name, last_name, approved, banned, confirmed, "
                + "personality_score, role, location_point) "
                + "VALUES ('1990-01-01', ?, ?, 'x', ?, 'Test', b'1', b'0', b'0', 0, 'USER', ST_SRID(POINT(28.9784, 41.0082), 4326))",
            username, username.replace('_', '-') + "@example.test", who);
    }

    private long insert(String sql, Object... args){
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for(int i = 0; i < args.length; i++){
                ps.setObject(i + 1, args[i]);
            }
            return ps;
        }, keys);
        return keys.getKey().longValue();
    }

    private long count(String fromWhere, Object... args){
        Long n = jdbc.queryForObject("SELECT COUNT(*) FROM " + fromWhere, Long.class, args);
        return n == null ? 0 : n;
    }
}
