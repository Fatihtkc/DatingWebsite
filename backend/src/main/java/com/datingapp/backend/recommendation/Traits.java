package com.datingapp.backend.recommendation;

import com.datingapp.backend.model.User;
import com.datingapp.backend.projection.NearbyUserProjection;
import com.datingapp.backend.validation.Ages;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * What the recommendation compares about a person. Values are enum names; a missing value and NO_PREFERENCE are null,
 * which means "says nothing" and never counts for or against anyone.
 */
public record Traits(String gender, Integer age, List<String> lifestyle, Set<String> hobbies){

    /** Two ages this close count as the same. */
    public static final int SIMILAR_AGE_YEARS = 3;

    /** The users columns behind {@link #lifestyle}, in its order. */
    static final List<String> LIFESTYLE_COLUMNS = List.of("relationship_type", "smoke", "alcohol", "diet", "body_type");

    private static final int MIN_WORD_LENGTH = 4;

    public static Traits of(User user, LocalDate today){
        return of(name(user.getGender()), Ages.ageOrNull(user.getBirthDate(), today), user.getHobbies(),
            name(user.getRelationshipType()), name(user.getSmoke()), name(user.getAlcohol()), name(user.getDiet()), name(user.getBodyType()));
    }

    public static Traits of(NearbyUserProjection user, LocalDate today){
        return of(user.getGender(), Ages.ageOrNull(user.getBirthDate(), today), user.getHobbies(),
            user.getRelationshipType(), user.getSmoke(), user.getAlcohol(), user.getDiet(), user.getBodyType());
    }

    /** lifestyle: one value for each of LIFESTYLE_COLUMNS, null allowed. */
    public static Traits of(String gender, Integer age, String hobbies, String... lifestyle){
        List<String> values = new ArrayList<>();
        for (String value : lifestyle){
            values.add("NO_PREFERENCE".equals(value) ? null : value);
        }
        return new Traits(gender, age, values, words(hobbies));
    }

    boolean sameGender(Traits other){
        return gender != null && gender.equals(other.gender);
    }

    boolean similarAge(Traits other){
        return age != null && other.age != null && Math.abs(age - other.age) <= SIMILAR_AGE_YEARS;
    }

    boolean sameLifestyle(Traits other, int index){
        return lifestyle.get(index) != null && Objects.equals(lifestyle.get(index), other.lifestyle.get(index));
    }

    private static Set<String> words(String text){
        if (text == null){
            return Set.of();
        }
        return Arrays.stream(text.toLowerCase(Locale.ROOT).split("[^\\p{L}]+"))
            .filter(word -> word.length() >= MIN_WORD_LENGTH).collect(Collectors.toUnmodifiableSet());
    }

    private static String name(Enum<?> value){
        return value != null ? value.name() : null;
    }
}
