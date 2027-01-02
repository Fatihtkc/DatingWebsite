package com.datingapp.backend.service.impl;

import java.util.stream.Collectors;
import java.util.function.Function;
import java.util.Set;
import java.util.Map;
import java.util.List;
import java.util.EnumMap;
import java.util.Comparator;
import java.util.ArrayList;
import java.time.LocalDateTime;
import com.datingapp.backend.service.StaffNames;
import com.datingapp.backend.repository.ReportQueries.Series;
import com.datingapp.backend.repository.ReportQueries;
import com.datingapp.backend.dto.stats.TeamReportDTO.QueueType;
import com.datingapp.backend.dto.stats.TeamReportDTO.Queue;
import com.datingapp.backend.dto.stats.TeamReportDTO.Member;
import com.datingapp.backend.dto.stats.TeamReportDTO;
import com.datingapp.backend.dto.stats.ActivityReportDTO.Day;
import com.datingapp.backend.dto.stats.ActivityReportDTO.Counts;
import com.datingapp.backend.dto.stats.ActivityReportDTO;
import com.datingapp.backend.dto.PhotoReviewDTO.Reviewer;
import com.datingapp.backend.dto.stats.UserStatsDTO;
import com.datingapp.backend.repository.UserRepository;
import com.datingapp.backend.service.UserStatsService;

import java.time.Clock;
import java.time.LocalDate;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserStatsServiceImpl implements UserStatsService {

    private final UserRepository userRepository;
    private final ReportQueries reports;
    private final StaffNames staffNames;
    private final Clock clock;

    /** Members only, deleted accounts left out; the average age is in completed years on today's date (F12). */
    @Override
    @Transactional(readOnly = true)
    public UserStatsDTO getStats(){
        return new UserStatsDTO(
            userRepository.countAllUsers(),
            userRepository.averageAgeOn(LocalDate.now(clock)),
            userRepository.genderDistribution(),
            userRepository.relationshipTypes()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public ActivityReportDTO activity(int days){
        LocalDate today = LocalDate.now(clock);
        LocalDate from = today.minusDays(days - 1L);
        LocalDate previousFrom = from.minusDays(days);

        Map<Series, Map<LocalDate, Long>> perDay = new EnumMap<>(Series.class);
        for (Series series : Series.values()){
            perDay.put(series, reports.perDay(series, previousFrom, today.plusDays(1)));
        }

        List<Day> daily = from.datesUntil(today.plusDays(1)).map(date -> new Day(date,
            on(perDay, Series.SIGN_UPS, date), on(perDay, Series.LIKES, date), on(perDay, Series.MATCHES, date), on(perDay, Series.MESSAGES, date))).toList();

        return new ActivityReportDTO(days, from, reports.activeSince(from.atStartOfDay()),
            counts(perDay, from, today.plusDays(1)), counts(perDay, previousFrom, from), daily);
    }

    private static long on(Map<Series, Map<LocalDate, Long>> perDay, Series series, LocalDate date){
        return perDay.get(series).getOrDefault(date, 0L);
    }

    private static Counts counts(Map<Series, Map<LocalDate, Long>> perDay, LocalDate from, LocalDate until){
        return new Counts(sum(perDay.get(Series.SIGN_UPS), from, until), sum(perDay.get(Series.LIKES), from, until),
            sum(perDay.get(Series.MATCHES), from, until), sum(perDay.get(Series.MESSAGES), from, until));
    }

    private static long sum(Map<LocalDate, Long> days, LocalDate from, LocalDate until){
        return from.datesUntil(until).mapToLong(date -> days.getOrDefault(date, 0L)).sum();
    }

    @Override
    @Transactional(readOnly = true)
    public TeamReportDTO team(int days){
        LocalDateTime since = LocalDate.now(clock).minusDays(days - 1L).atStartOfDay();

        List<Queue> queues = new ArrayList<>();
        Map<QueueType, Map<StaffNames.Key, Long>> decisions = new EnumMap<>(QueueType.class);
        for (QueueType type : QueueType.values()){
            ReportQueries.Waiting waiting = reports.waiting(type);
            queues.add(new Queue(type, waiting.count(), waiting.oldest(), reports.medianMinutes(type, since)));
            decisions.put(type, reports.decisionsPerReviewer(type, since));
        }

        Set<StaffNames.Key> people = decisions.values().stream().flatMap(byPerson -> byPerson.keySet().stream()).collect(Collectors.toSet());
        Function<StaffNames.Key, Reviewer> names = staffNames.load(people);
        List<Member> staff = people.stream().map(key -> {
            long members = decisions.get(QueueType.MEMBERS).getOrDefault(key, 0L);
            long photos = decisions.get(QueueType.PHOTOS).getOrDefault(key, 0L);
            long verifications = decisions.get(QueueType.VERIFICATIONS).getOrDefault(key, 0L);
            long complaints = decisions.get(QueueType.COMPLAINTS).getOrDefault(key, 0L);
            long appeals = decisions.get(QueueType.APPEALS).getOrDefault(key, 0L);
            return new Member(key.type(), key.id(), names.apply(key).name(), members, photos, verifications, complaints, appeals,
                members + photos + verifications + complaints + appeals);
        }).sorted(Comparator.comparingLong(Member::total).reversed().thenComparing(Member::type).thenComparing(Member::id)).toList();

        return new TeamReportDTO(days, queues, staff);
    }
}
