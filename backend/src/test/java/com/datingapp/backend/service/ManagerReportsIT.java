package com.datingapp.backend.service;

import com.datingapp.backend.dto.StaffActionDTO;
import com.datingapp.backend.dto.manager.ManagerCreateDTO;
import com.datingapp.backend.dto.moderator.ModeratorCreateDTO;
import com.datingapp.backend.dto.moderator.ModeratorUpdateDTO;
import com.datingapp.backend.dto.stats.ActivityReportDTO;
import com.datingapp.backend.dto.stats.TeamReportDTO;
import com.datingapp.backend.dto.stats.TeamReportDTO.QueueType;
import com.datingapp.backend.dto.user.UserAdminDTO;
import com.datingapp.backend.enums.MemberStatus;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.enums.StaffActionType;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.support.MySqlIntegrationTest;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/** V20 on MySQL: the managers' reports, the staff action history and the member filter. Rolled back after each test. */
@MySqlIntegrationTest
@Transactional
class ManagerReportsIT {

    @Autowired private UserStatsService statsService;
    @Autowired private ManagerService managerService;
    @Autowired private StaffActionLog staffActions;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private Clock clock;

    private LocalDateTime noon;

    @BeforeEach
    void emptyTables(){
        // Other test classes commit rows; this one counts everything, inside a transaction that is rolled back.
        for (String table : List.of("user_likes", "matches", "messages", "conversations", "photo_reviews", "account_decisions", "user_images", "complaint_images", "complaints", "users")){
            jdbc.update("DELETE FROM " + table);
        }
        noon = LocalDate.now(clock).atTime(0, 30);
    }

    @AfterEach
    void signOut(){
        SecurityContextHolder.clearContext();
    }

    @Test
    void countsEachDayOfThePeriodAndThePeriodBefore(){
        long ann = member("ann", noon.minusDays(6), true, false);
        long ben = member("ben", noon.minusDays(7), true, false);
        long old = member("old", null, true, false);
        jdbc.update("UPDATE users SET last_active_at = ? WHERE id = ?", noon.minusDays(1), ann);
        jdbc.update("UPDATE users SET last_active_at = ? WHERE id = ?", noon.minusDays(20), ben);
        like(ann, ben, noon);
        like(ben, ann, noon.minusDays(2));
        like(ann, old, noon.minusDays(9));
        like(old, ann, noon.minusDays(40)); // outside both periods

        ActivityReportDTO report = statsService.activity(7);

        assertThat(report.from()).isEqualTo(LocalDate.now(clock).minusDays(6));
        assertThat(report.daily()).hasSize(7).extracting(ActivityReportDTO.Day::likes).containsExactly(0L, 0L, 0L, 0L, 1L, 0L, 1L);
        assertThat(report.daily().get(0).signUps()).isEqualTo(1);
        assertThat(report.current()).isEqualTo(new ActivityReportDTO.Counts(1, 2, 0, 0));
        assertThat(report.previous()).isEqualTo(new ActivityReportDTO.Counts(1, 1, 0, 0));
        assertThat(report.activeMembers()).isEqualTo(1);
    }

    @Test
    void showsTheQueuesTheMedianWaitAndWhoDecided(){
        long waiting = member("wait", noon.minusDays(3), false, false);
        member("banned", noon.minusDays(5), false, true);
        long[] decided = {member("a", noon.minusDays(2), true, false), member("b", noon.minusDays(2), true, false), member("c", noon.minusDays(2), true, false)};
        int[] hours = {1, 2, 30};
        for (int i = 0; i < decided.length; i++){
            jdbc.update("INSERT INTO account_decisions (user_id, decision, reviewer_type, reviewer_id, decided_at) VALUES (?, 'APPROVED', 'MODERATOR', 900001, ?)",
                decided[i], noon.minusDays(2).plusHours(hours[i]));
        }
        jdbc.update("INSERT INTO complaints (complainant_id, complained_id, reason, complaint_date, status) VALUES (?, ?, 'x', ?, 'OPEN')", decided[0], waiting, noon.minusDays(8));

        TeamReportDTO report = statsService.team(7);

        assertThat(report.queues()).extracting(TeamReportDTO.Queue::type, TeamReportDTO.Queue::waiting, TeamReportDTO.Queue::oldestSince, TeamReportDTO.Queue::medianMinutes)
            .containsExactly(tuple(QueueType.MEMBERS, 1L, noon.minusDays(3), 120L), tuple(QueueType.PHOTOS, 0L, null, null),
                tuple(QueueType.VERIFICATIONS, 0L, null, null), tuple(QueueType.COMPLAINTS, 1L, noon.minusDays(8), null),
                tuple(QueueType.APPEALS, 0L, null, null));
        assertThat(report.staff()).containsExactly(new TeamReportDTO.Member(Role.MODERATOR, 900001L, null, 3, 0, 0, 0, 0, 3));
    }

    @Test
    void recordsWhatAManagerDoesToStaffAccounts(){
        ManagerCreateDTO boss = new ManagerCreateDTO();
        boss.setFirstName("Bea"); boss.setLastName("Boss"); boss.setEmail("v20-boss@example.test"); boss.setPhone("+4900020001"); boss.setPassword("StrongPassword123");
        long manager = managerService.hireManager(boss, null).getId(); // nobody is signed in: the server
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
            new CustomUserDetails(manager, "v20-boss@example.test", "", Role.MANAGER, false, 0), null, List.of()));

        ModeratorCreateDTO hire = new ModeratorCreateDTO();
        hire.setFirstName("Max"); hire.setLastName("Mod"); hire.setEmail("v20-mod@example.test"); hire.setPhone("+4900020002"); hire.setPassword("StrongPassword123");
        long moderator = managerService.hireModerator(hire, null).getId();
        managerService.updateModerator(moderator, change("v20-mod@example.test"), null);
        managerService.updateModerator(moderator, change("v20-new@example.test"), null);
        managerService.fireModerator(moderator);
        managerService.fireModerator(moderator); // already gone: nothing happened, nothing is recorded

        assertThat(staffActions.history(PageRequest.of(0, 5)).getContent())
            .extracting(StaffActionDTO::action, StaffActionDTO::targetId, StaffActionDTO::targetName, StaffActionDTO::actorId, StaffActionDTO::actorName)
            .containsExactly(
                tuple(StaffActionType.REMOVED, moderator, "Max Mod", manager, "Bea Boss"),
                tuple(StaffActionType.EMAIL_CHANGED, moderator, "Max Mod", manager, "Bea Boss"),
                tuple(StaffActionType.UPDATED, moderator, "Max Mod", manager, "Bea Boss"),
                tuple(StaffActionType.HIRED, moderator, "Max Mod", manager, "Bea Boss"),
                tuple(StaffActionType.HIRED, manager, "Bea Boss", null, null));
    }

    @Test
    void filtersMembersByStatus(){
        member("wait", noon, false, false);
        member("ok", noon, true, false);
        member("bad", noon, true, true);

        assertThat(names(MemberStatus.PENDING)).containsExactly("v20_wait");
        assertThat(names(MemberStatus.APPROVED)).containsExactly("v20_ok");
        assertThat(names(MemberStatus.BANNED)).containsExactly("v20_bad");
        assertThat(names(null)).hasSize(3);
    }

    private List<String> names(MemberStatus status){
        return managerService.searchUsers("", status, PageRequest.of(0, 20)).map(UserAdminDTO::getUsername).getContent();
    }

    private static ModeratorUpdateDTO change(String email){
        ModeratorUpdateDTO dto = new ModeratorUpdateDTO();
        dto.setFirstName("Max"); dto.setLastName("Mod"); dto.setEmail(email); dto.setPhone("+4900020002");
        return dto;
    }

    private void like(long from, long to, LocalDateTime at){
        jdbc.update("INSERT INTO user_likes (liker_id, liked_id, liked_at) VALUES (?, ?, ?)", from, to, at);
    }

    private long member(String name, LocalDateTime createdAt, boolean approved, boolean banned){
        jdbc.update("INSERT INTO users (username, email, password, first_name, last_name, birth_date, role, approved, banned, created_at, location_point) "
            + "VALUES (?, ?, 'x', ?, 'V20', '1990-01-01', 'USER', ?, ?, ?, ST_GeomFromText('POINT(41 29)', 4326))",
            "v20_" + name, "v20-" + name + "@example.test", name, approved, banned, createdAt);
        return jdbc.queryForObject("SELECT id FROM users WHERE username = ?", Long.class, "v20_" + name);
    }
}
