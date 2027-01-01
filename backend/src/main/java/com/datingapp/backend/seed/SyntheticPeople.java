package com.datingapp.backend.seed;

import com.datingapp.backend.enums.Alcohol;
import com.datingapp.backend.enums.BodyType;
import com.datingapp.backend.enums.Diet;
import com.datingapp.backend.enums.Gender;
import com.datingapp.backend.enums.RelationshipType;
import com.datingapp.backend.enums.Smoking;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Invented people for the synthetic seed. Deterministic: the same count and random seed always give the same people,
 * which is what makes the seed safe to run again (a person is found by their e-mail address and not created twice).
 * Names are random combinations of common first and last names; nobody is modelled on a real person. Every profile
 * says it is synthetic, and every address is {@code seed-NNN@seed.soulm.test} (a reserved test domain).
 */
public final class SyntheticPeople {

    public static final String DOMAIN = "seed.soulm.test";
    public static final String MARK = "(Synthetic test profile)";

    public enum Status { APPROVED, PENDING, BANNED }

    public enum Completeness { FULL, PARTIAL, MINIMAL }

    public record Person(int index, String username, String email, String firstName, String lastName, Gender gender,
            LocalDate birthDate, Double height, String city, double latitude, double longitude, String bio, String hobbies,
            String favoriteMusic, String weekendPlans, RelationshipType relationshipType, BodyType bodyType, Smoking smoke,
            Alcohol alcohol, Diet diet, Completeness completeness, Status status, int photoCount, boolean active){
    }

    private static final String[] WOMEN = {"Ayse", "Elif", "Zeynep", "Defne", "Ece", "Irem", "Lara", "Mina", "Naz", "Ada", "Asli", "Buse",
        "Cansu", "Derya", "Esra", "Gizem", "Hande", "Ipek", "Melis", "Nehir", "Pelin", "Selin", "Tugce", "Yasemin", "Emma", "Sofia",
        "Lea", "Nora", "Maya", "Clara", "Ines", "Leyla", "Dila", "Ezgi", "Sena", "Simge", "Ceren", "Duru", "Eylul", "Bahar"};
    private static final String[] MEN = {"Emre", "Can", "Mert", "Kaan", "Baris", "Burak", "Cem", "Deniz", "Efe", "Eren", "Hakan", "Ilker",
        "Kerem", "Levent", "Murat", "Onur", "Ozan", "Serkan", "Tolga", "Umut", "Volkan", "Yigit", "Arda", "Alp", "Leo", "Noah", "Luca",
        "Adam", "Elias", "Jonas", "Omer", "Selim", "Tarik", "Batu", "Doruk", "Ege", "Kuzey", "Mete", "Sarp", "Tuna"};
    private static final String[] LAST = {"Aydin", "Arslan", "Celik", "Demir", "Dogan", "Erdem", "Guler", "Kaplan", "Kara", "Koc", "Kurt",
        "Ozdemir", "Ozkan", "Polat", "Sahin", "Simsek", "Tekin", "Turan", "Uysal", "Yavuz", "Yildiz", "Aksu", "Bulut", "Cetin", "Duman",
        "Eren", "Gunes", "Inan", "Keskin", "Oral", "Sezer", "Tas", "Ucar", "Yalcin", "Zengin", "Akin", "Bozkurt", "Coskun", "Durmaz", "Esen"};

    /** City, latitude, longitude, share: most people are around Istanbul (where the E2E members live). */
    private record City(String name, double lat, double lon, double spreadKm, int weight){
    }

    private static final City[] CITIES = {
        new City("Istanbul", 41.008, 28.978, 18, 55), new City("Istanbul (Asian side)", 40.990, 29.100, 15, 15),
        new City("Kocaeli", 40.766, 29.940, 12, 6), new City("Bursa", 40.183, 29.067, 12, 8),
        new City("Ankara", 39.933, 32.859, 15, 8), new City("Izmir", 38.423, 27.143, 15, 8)};

    private static final String[] OPENERS = {"Coffee first, then everything else.", "Looking for someone to explore the city with.",
        "Weekend hiker, weekday planner.", "I collect good books and bad puns.", "Happiest near the sea.",
        "Learning to cook one recipe at a time.", "Concert tickets are my love language.", "Quietly competitive at board games.",
        "Sunsets, long walks and honest conversations.", "New to the area and curious about everything.",
        "Dog person, but cats seem to like me.", "Always planning the next trip.", "Morning runner, evening reader.",
        "I take photos of doors. Yes, doors.", "Fluent in sarcasm and Turkish coffee."};
    private static final String[] HOBBIES = {"hiking", "cycling", "photography", "yoga", "cooking", "board games", "reading", "swimming",
        "climbing", "painting", "tennis", "running", "chess", "gardening", "travel", "dancing", "pottery", "camping", "film", "baking"};
    private static final String[] MUSIC = {"jazz", "indie rock", "Turkish pop", "classical", "electronic", "hip hop", "folk", "soul",
        "lo-fi", "rock", "R&B", "anatolian rock"};
    private static final String[] WEEKENDS = {"Brunch and a long walk by the water.", "Exploring a new neighbourhood.",
        "A day trip out of the city.", "Farmers market, then cooking for friends.", "Live music if I can find it.",
        "A good book in a quiet cafe.", "On a trail somewhere green.", "Museums when it rains, the coast when it does not."};

    private SyntheticPeople(){
    }

    public static String emailOf(int index){
        return String.format(Locale.ROOT, "seed-%03d@%s", index, DOMAIN);
    }

    public static List<Person> generate(int count, long seed, LocalDate today){
        Random random = new Random(seed);
        List<Person> people = new ArrayList<>(count);
        for (int index = 1; index <= count; index++){
            Gender gender = random.nextInt(100) < 52 ? Gender.FEMALE : Gender.MALE;
            String first = pick(random, gender == Gender.FEMALE ? WOMEN : MEN);
            String last = pick(random, LAST);
            // 18 to 59, more people in their twenties and thirties.
            int age = 18 + (int) Math.min(41, Math.abs(random.nextGaussian() * 11 + 11));
            LocalDate birthDate = today.minusYears(age).minusDays(1 + random.nextInt(360));
            City city = weightedCity(random);
            double distanceKm = Math.abs(random.nextGaussian()) * city.spreadKm();
            double bearing = random.nextDouble() * 2 * Math.PI;
            double lat = city.lat() + (distanceKm / 111.0) * Math.cos(bearing);
            double lon = city.lon() + (distanceKm / (111.0 * Math.cos(Math.toRadians(city.lat())))) * Math.sin(bearing);

            int completenessRoll = random.nextInt(100);
            Completeness completeness = completenessRoll < 50 ? Completeness.FULL : completenessRoll < 80 ? Completeness.PARTIAL : Completeness.MINIMAL;
            boolean full = completeness == Completeness.FULL;
            boolean some = completeness != Completeness.MINIMAL;

            String hobbies = some ? pickSeveral(random, HOBBIES, 2 + random.nextInt(3)) : null;
            String bio = (some ? pick(random, OPENERS) + " " : "") + MARK;
            Double height = some ? (double) (gender == Gender.FEMALE ? 155 + random.nextInt(25) : 165 + random.nextInt(28)) : null;

            int statusRoll = random.nextInt(100);
            Status status = statusRoll < 88 ? Status.APPROVED : statusRoll < 96 ? Status.PENDING : Status.BANNED;
            int photoRoll = random.nextInt(100);
            int photos = photoRoll < 20 ? 0 : photoRoll < 70 ? 1 : 2;
            boolean active = random.nextInt(100) < 70;

            people.add(new Person(index, String.format(Locale.ROOT, "seed_%03d", index), emailOf(index), first, last, gender, birthDate,
                height, city.name(), round(lat), round(lon), bio, hobbies,
                some ? pick(random, MUSIC) : null, full ? pick(random, WEEKENDS) : null,
                some ? pick(random, RelationshipType.values()) : null,
                full ? pick(random, BodyType.values()) : null, full ? pick(random, Smoking.values()) : null,
                full ? pick(random, Alcohol.values()) : null, full ? pick(random, Diet.values()) : null,
                completeness, status, photos, active));
        }
        return people;
    }

    private static City weightedCity(Random random){
        int total = 0;
        for (City city : CITIES){
            total += city.weight();
        }
        int roll = random.nextInt(total);
        for (City city : CITIES){
            roll -= city.weight();
            if (roll < 0){
                return city;
            }
        }
        return CITIES[0];
    }

    private static double round(double value){
        return Math.round(value * 1000d) / 1000d;
    }

    private static <T> T pick(Random random, T[] values){
        return values[random.nextInt(values.length)];
    }

    private static String pickSeveral(Random random, String[] values, int count){
        List<String> chosen = new ArrayList<>();
        while (chosen.size() < count){
            String value = pick(random, values);
            if (!chosen.contains(value)){
                chosen.add(value);
            }
        }
        return String.join(", ", chosen);
    }
}
