package com.datingapp.backend.recommendation;

import java.util.List;

/**
 * How many people someone liked (or passed on), and how many of those resemble one given person: the same gender,
 * a similar age, and the same value for each lifestyle trait.
 */
public record Tally(int total, int sameGender, int similarAge, List<Integer> sameLifestyle){

    public static final Tally NONE = new Tally(0, 0, 0, Traits.LIFESTYLE_COLUMNS.stream().map(column -> 0).toList());

    static Tally of(List<Traits> people, Traits person){
        return new Tally(people.size(),
            (int) people.stream().filter(person::sameGender).count(),
            (int) people.stream().filter(person::similarAge).count(),
            java.util.stream.IntStream.range(0, Traits.LIFESTYLE_COLUMNS.size())
                .mapToObj(i -> (int) people.stream().filter(other -> person.sameLifestyle(other, i)).count()).toList());
    }
}
