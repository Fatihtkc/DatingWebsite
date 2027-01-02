package com.datingapp.backend.seed;

import com.datingapp.backend.enums.PhotoRejectionReason;
import com.datingapp.backend.enums.ComplaintResolution;
import com.datingapp.backend.enums.BanReason;
import com.datingapp.backend.dto.ImageDTO;
import com.datingapp.backend.dto.complaint.ComplaintCreateDTO;
import com.datingapp.backend.dto.complaint.ComplaintDTO;
import com.datingapp.backend.dto.manager.ManagerCreateDTO;
import com.datingapp.backend.dto.message.SendMessageDTO;
import com.datingapp.backend.dto.moderator.ModeratorCreateDTO;
import com.datingapp.backend.dto.user.UserCreateDTO;
import com.datingapp.backend.enums.Gender;
import com.datingapp.backend.enums.ModerationStatus;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.model.EmailVerification;
import com.datingapp.backend.model.Moderator;
import com.datingapp.backend.repository.EmailVerificationRepository;
import com.datingapp.backend.repository.ManagerRepository;
import com.datingapp.backend.repository.ModeratorRepository;
import com.datingapp.backend.repository.UserRepository;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.seed.SyntheticPeople.Person;
import com.datingapp.backend.seed.SyntheticPeople.Status;
import com.datingapp.backend.service.ComplaintService;
import com.datingapp.backend.service.ConversationService;
import com.datingapp.backend.service.LikeService;
import com.datingapp.backend.service.ManagerService;
import com.datingapp.backend.service.MatchService;
import com.datingapp.backend.service.MessageService;
import com.datingapp.backend.service.ModerationService;
import com.datingapp.backend.service.UserImageService;
import com.datingapp.backend.service.UserService;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Fills a throwaway local database with invented members and their history, through the application's own services
 * (so every business rule applies): accounts by {@code UserService.createUser}, photos by the photo upload, photo and
 * account decisions by a seed moderator through the moderation services (recorded in photo_reviews), likes, matches,
 * conversations, messages and complaints by their services, and notifications as those services write them.
 * Direct SQL is only used to read (what exists already, and the final counts).
 * <p>
 * Safe to run again: the people are deterministic ({@link SyntheticPeople}), and every step skips what is already
 * there (an account by e-mail, photos when a member has any, a like, a match, a conversation with messages, a
 * complaint with the same parties and reason). Only {@link SeedGuard}-approved databases are ever touched.
 */
@Slf4j
@Component
@Profile("seed")
@RequiredArgsConstructor
public class SyntheticDataSeeder {

    public static final String MODERATOR_EMAIL = "seed-moderator@" + SyntheticPeople.DOMAIN;
    public static final String MANAGER_EMAIL = "seed-manager@" + SyntheticPeople.DOMAIN;

    private final UserService userService;
    private final UserImageService userImageService;
    private final ModerationService moderationService;
    private final LikeService likeService;
    private final MatchService matchService;
    private final ConversationService conversationService;
    private final MessageService messageService;
    private final ComplaintService complaintService;
    private final ManagerService managerService;
    private final EmailVerificationRepository emailVerificationRepository;
    private final UserRepository userRepository;
    private final ModeratorRepository moderatorRepository;
    private final ManagerRepository managerRepository;
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final ObjectMapper objectMapper;

    /** What to create. The targets are starting points; the counts reached are in the report. */
    public record Settings(int users, int mutualPairs, int extraLikes, int conversations, int minMessages, int maxMessages,
            int complaints, long randomSeed, Path photosDir){

        public static Settings defaults(Path photosDir){
            return new Settings(500, 520, 2600, 400, 10, 18, 110, 20261222L, photosDir);
        }
    }

    /** Passwords chosen in this run (null when the account existed already and its password was kept). */
    public record Credentials(String moderatorPassword, String managerPassword, String memberPassword){
    }

    private record Photo(Path path, Gender gender){
    }

    public Credentials run(Settings settings, Credentials known){

        Credentials credentials = new Credentials(
            ensureModerator(known.moderatorPassword()),
            ensureManager(known.managerPassword()),
            known.memberPassword() != null ? known.memberPassword() : SeedPasswords.generate());
        CustomUserDetails moderator = moderatorPrincipal();

        LocalDate today = LocalDate.now(clock);
        List<Person> people = SyntheticPeople.generate(settings.users(), settings.randomSeed(), today);
        // One random source per step (and per conversation and complaint), so a step that skips work on a second run
        // never shifts what the later steps choose.
        Random random = new Random(settings.randomSeed() + 2);
        Map<Integer, Long> ids = new LinkedHashMap<>();

        log.info("Seed: members ({})", people.size());
        for (Person person : people){
            ids.put(person.index(), ensureMember(person, credentials.memberPassword()));
        }

        log.info("Seed: photos");
        List<Photo> photos = loadPhotos(settings.photosDir());
        for (Person person : people){
            addPhotos(person, ids.get(person.index()), photos, new Random(settings.randomSeed() * 31 + person.index()), moderator);
        }

        log.info("Seed: account decisions");
        for (Person person : people){
            if (person.status() != Status.PENDING && !isApproved(ids.get(person.index()))){
                moderationService.approveUser(ids.get(person.index()), moderator);
            }
        }

        List<Person> visible = people.stream().filter(person -> person.status() != Status.PENDING).toList();
        log.info("Seed: likes and matches");
        Set<String> pairs = new HashSet<>();
        int made = 0;
        for (int attempt = 0; made < settings.mutualPairs() && attempt < settings.mutualPairs() * 20; attempt++){
            Person a = visible.get(random.nextInt(visible.size()));
            Person b = visible.get(random.nextInt(visible.size()));
            if (a.index() == b.index() || a.gender() == b.gender() && random.nextInt(4) != 0 || !pairs.add(key(a, b))){
                continue;
            }
            long first = ids.get(a.index());
            long second = ids.get(b.index());
            like(first, second);
            like(second, first);
            if (!matchService.isMatched(first, second)){
                matchService.createMatch(first, second);
            }
            made++;
        }
        List<Person> active = visible.stream().filter(Person::active).toList();
        for (int i = 0; i < settings.extraLikes(); i++){
            Person liker = active.get(random.nextInt(active.size()));
            Person liked = visible.get(random.nextInt(visible.size()));
            if (liker.index() != liked.index() && !pairs.contains(key(liker, liked))){
                like(ids.get(liker.index()), ids.get(liked.index()));
            }
        }

        log.info("Seed: conversations and messages");
        List<String> matched = new ArrayList<>(pairs);
        for (int i = 0; i < Math.min(settings.conversations(), matched.size()); i++){
            String[] parts = matched.get(i).split("-");
            long a = ids.get(Integer.parseInt(parts[0]));
            long b = ids.get(Integer.parseInt(parts[1]));
            long conversation = conversationService.getOrCreateConversation(a, b).getId();
            if (count("SELECT COUNT(*) FROM messages WHERE conversation_id = ?", conversation) > 0){
                continue;
            }
            Random talk = new Random(settings.randomSeed() * 17 + matched.get(i).hashCode());
            int messages = settings.minMessages() + talk.nextInt(settings.maxMessages() - settings.minMessages() + 1);
            for (int m = 0; m < messages; m++){
                long sender = m % 2 == 0 ? a : b;
                messageService.saveMessage(member(sender), new SendMessageDTO(conversation, SeedTexts.message(talk, m), false, null));
            }
        }

        log.info("Seed: complaints");
        for (int i = 0; i < settings.complaints(); i++){
            Random report = new Random(settings.randomSeed() * 13 + i);
            Person by = visible.get(report.nextInt(visible.size()));
            Person about = people.get(report.nextInt(people.size()));
            String reason = SeedTexts.complaint(report);
            boolean resolve = report.nextInt(100) < 30;
            long byId = ids.get(by.index());
            long aboutId = ids.get(about.index());
            if (byId == aboutId || count("SELECT COUNT(*) FROM complaints WHERE complainant_id = ? AND complained_id = ? AND reason = ?", byId, aboutId, reason) > 0){
                continue;
            }
            ComplaintCreateDTO dto = new ComplaintCreateDTO();
            dto.setComplainedId(aboutId);
            dto.setReason(reason);
            ComplaintDTO complaint = complaintService.createComplaint(byId, dto, List.of());
            if (resolve){
                complaintService.resolveComplaint(complaint.getId(), moderator, ComplaintResolution.values()[i % ComplaintResolution.values().length]);
            }
        }

        log.info("Seed: bans");
        for (Person person : people){
            if (person.status() == Status.BANNED && !isBanned(ids.get(person.index()))){
                moderationService.banUser(ids.get(person.index()), BanReason.values()[person.index() % BanReason.values().length], moderator);
            }
        }
        return credentials;
    }

    // ---------------------------------------------------------------- accounts

    private long ensureMember(Person person, String password){
        return userRepository.findByEmail(person.email()).map(user -> user.getId()).orElseGet(() -> {
            // The address is a reserved test domain that receives no mail: the verification a person would do with
            // the e-mailed code is recorded directly, as /api/auth/verify would.
            LocalDateTime now = LocalDateTime.now(clock);
            EmailVerification verification = new EmailVerification();
            verification.setEmail(person.email());
            verification.setVerifiedAt(now);
            verification.setExpiresAt(now.plusMinutes(15));
            emailVerificationRepository.save(verification);
            return userService.createUser(toCreateDto(person, password)).getId();
        });
    }

    private UserCreateDTO toCreateDto(Person person, String password){
        UserCreateDTO dto = new UserCreateDTO();
        dto.setUsername(person.username());
        dto.setFirstName(person.firstName());
        dto.setLastName(person.lastName());
        dto.setEmail(person.email());
        dto.setPassword(password);
        dto.setBirthDate(person.birthDate());
        dto.setGender(person.gender());
        dto.setHeight(person.height());
        dto.setLocation(person.city());
        dto.setShorterBio(person.bio());
        dto.setHobbies(person.hobbies());
        dto.setFavoriteMusic(person.favoriteMusic());
        dto.setWeekendPlans(person.weekendPlans());
        dto.setRelationshipType(person.relationshipType());
        dto.setBodyType(person.bodyType());
        dto.setSmoke(person.smoke());
        dto.setAlcohol(person.alcohol());
        dto.setDiet(person.diet());
        dto.setLatitude(person.latitude());
        dto.setLongitude(person.longitude());
        return dto;
    }

    /** Hires the seed moderator through the manager service, unless it exists; returns the new password or null. */
    private String ensureModerator(String knownPassword){
        if (moderatorRepository.findByEmail(MODERATOR_EMAIL).isPresent()){
            return knownPassword;
        }
        String password = SeedPasswords.generate();
        ModeratorCreateDTO dto = new ModeratorCreateDTO();
        dto.setFirstName("Seed");
        dto.setLastName("Moderator");
        dto.setEmail(MODERATOR_EMAIL);
        dto.setPassword(password);
        dto.setPhone("+905559990001");
        dto.setStartDate(LocalDate.now(clock));
        managerService.hireModerator(dto, null);
        return password;
    }

    private String ensureManager(String knownPassword){
        if (managerRepository.findByEmail(MANAGER_EMAIL).isPresent()){
            return knownPassword;
        }
        String password = SeedPasswords.generate();
        ManagerCreateDTO dto = new ManagerCreateDTO();
        dto.setFirstName("Seed");
        dto.setLastName("Manager");
        dto.setEmail(MANAGER_EMAIL);
        dto.setPassword(password);
        dto.setPhone("+905559990002");
        dto.setStartDate(LocalDate.now(clock));
        managerService.hireManager(dto, null);
        return password;
    }

    private CustomUserDetails moderatorPrincipal(){
        Moderator moderator = moderatorRepository.findByEmail(MODERATOR_EMAIL).orElseThrow();
        return new CustomUserDetails(moderator.getId(), moderator.getEmail(), moderator.getPassword(), Role.MODERATOR, false);
    }

    private CustomUserDetails member(long id){
        String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, id);
        return new CustomUserDetails(id, email, "", Role.USER, false);
    }

    // ---------------------------------------------------------------- photos

    private List<Photo> loadPhotos(Path dir){
        Path manifest = dir.resolve("manifest.json");
        if (!Files.isRegularFile(manifest)){
            log.warn("Seed: no photo manifest at {}; members get no photos", manifest);
            return List.of();
        }
        try{
            List<Photo> photos = new ArrayList<>();
            for (JsonNode node : objectMapper.readTree(manifest.toFile())){
                Path file = dir.resolve(node.get("file").asString()).normalize();
                if (file.startsWith(dir.normalize()) && Files.isRegularFile(file)){
                    photos.add(new Photo(file, Gender.valueOf(node.get("gender").asString())));
                }
            }
            return photos;
        } catch (tools.jackson.core.JacksonException e){
            throw new IllegalStateException("The photo manifest could not be read", e);
        }
    }

    /**
     * Uploads the person's photos through the member photo upload (stored PENDING by the manual provider), then the
     * seed moderator decides on each through the moderation service: most approved, a few left waiting, a few rejected.
     */
    private void addPhotos(Person person, long userId, List<Photo> photos, Random random, CustomUserDetails moderator){
        List<Photo> pool = photos.stream().filter(photo -> photo.gender() == person.gender()).toList();
        if (person.photoCount() == 0 || pool.isEmpty() || !userImageService.findOwnImages(userId).isEmpty()){
            return;
        }
        List<org.springframework.web.multipart.MultipartFile> files = new ArrayList<>();
        Set<Integer> used = new HashSet<>();
        for (int i = 0; i < person.photoCount() && used.size() < pool.size(); i++){
            int pick = (person.index() * 7 + i * 3) % pool.size();
            while (!used.add(pick)){
                pick = (pick + 1) % pool.size();
            }
            Photo photo = pool.get(pick);
            try{
                files.add(new SeedPhotoFile(photo.path().getFileName().toString(), Files.readAllBytes(photo.path())));
            } catch (IOException e){
                throw new IllegalStateException("A seed photo could not be read", e);
            }
        }
        for (ImageDTO image : userImageService.addUserImages(userId, files).getAccepted()){
            if (image.getModerationStatus() != ModerationStatus.PENDING){
                continue;
            }
            int roll = random.nextInt(100);
            if (roll < 90){
                userImageService.approveImage(image.getId(), moderator);
            } else if (roll < 97){
                // left for a moderator: the Photos queue has work in it
            } else {
                userImageService.rejectImage(image.getId(), PhotoRejectionReason.values()[roll % PhotoRejectionReason.values().length], moderator);
            }
        }
    }

    // ---------------------------------------------------------------- relations

    private void like(long liker, long liked){
        if (count("SELECT COUNT(*) FROM user_likes WHERE liker_id = ? AND liked_id = ?", liker, liked) == 0){
            likeService.addLike(liker, liked);
        }
    }

    private boolean isApproved(long id){
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT approved FROM users WHERE id = ?", Boolean.class, id));
    }

    private boolean isBanned(long id){
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT banned FROM users WHERE id = ?", Boolean.class, id));
    }

    private static String key(Person a, Person b){
        return Math.min(a.index(), b.index()) + "-" + Math.max(a.index(), b.index());
    }

    private long count(String sql, Object... args){
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }

    /** Rows that belong to the synthetic data, for the report. */
    public Map<String, Long> report(){
        String seed = "%@" + SyntheticPeople.DOMAIN;
        Map<String, Long> counts = new LinkedHashMap<>();
        counts.put("members", count("SELECT COUNT(*) FROM users WHERE email LIKE ?", seed));
        counts.put("members approved", count("SELECT COUNT(*) FROM users WHERE email LIKE ? AND approved = TRUE AND banned = FALSE", seed));
        counts.put("members waiting for approval", count("SELECT COUNT(*) FROM users WHERE email LIKE ? AND approved = FALSE", seed));
        counts.put("members banned", count("SELECT COUNT(*) FROM users WHERE email LIKE ? AND banned = TRUE", seed));
        counts.put("members with photos", count("SELECT COUNT(DISTINCT i.user_id) FROM user_images i JOIN users u ON u.id = i.user_id WHERE u.email LIKE ?", seed));
        Map<String, Long> photos = new HashMap<>();
        jdbc.query("SELECT i.moderation_status, COUNT(*) FROM user_images i JOIN users u ON u.id = i.user_id WHERE u.email LIKE ? GROUP BY i.moderation_status",
            row -> {
                photos.put(row.getString(1), row.getLong(2));
            }, seed);
        counts.put("photos approved", photos.getOrDefault("APPROVED", 0L));
        counts.put("photos waiting for review", photos.getOrDefault("PENDING", 0L));
        counts.put("photos rejected", photos.getOrDefault("REJECTED", 0L));
        counts.put("photo decisions recorded", count("SELECT COUNT(*) FROM photo_reviews r JOIN users u ON u.id = r.user_id WHERE u.email LIKE ?", seed));
        counts.put("likes", count("SELECT COUNT(*) FROM user_likes l JOIN users u ON u.id = l.liker_id WHERE u.email LIKE ?", seed));
        counts.put("matches", count("SELECT COUNT(*) FROM matches m JOIN users u ON u.id = m.user1_id WHERE u.email LIKE ?", seed));
        counts.put("conversations", count("SELECT COUNT(*) FROM conversations c JOIN users u ON u.id = c.user1_id WHERE u.email LIKE ?", seed));
        counts.put("messages", count("SELECT COUNT(*) FROM messages m JOIN users u ON u.id = m.sender_id WHERE u.email LIKE ?", seed));
        counts.put("complaints", count("SELECT COUNT(*) FROM complaints c JOIN users u ON u.id = c.complainant_id WHERE u.email LIKE ?", seed));
        counts.put("complaints resolved", count("SELECT COUNT(*) FROM complaints c JOIN users u ON u.id = c.complainant_id WHERE u.email LIKE ? AND c.status = 'RESOLVED'", seed));
        counts.put("notifications", count("SELECT COUNT(*) FROM notifications n JOIN users u ON u.id = n.recipient_id WHERE u.email LIKE ?", seed));
        return counts;
    }
}
