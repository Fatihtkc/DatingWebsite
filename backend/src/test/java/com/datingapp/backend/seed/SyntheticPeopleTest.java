package com.datingapp.backend.seed;

import com.datingapp.backend.enums.Gender;
import com.datingapp.backend.seed.SyntheticPeople.Person;
import com.datingapp.backend.seed.SyntheticPeople.Status;

import java.time.LocalDate;
import java.time.Period;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The invented people: deterministic, varied, adult, clearly synthetic. */
class SyntheticPeopleTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 22);

    @Test
    void theSameSeedGivesTheSamePeople(){
        assertThat(SyntheticPeople.generate(500, 42, TODAY)).isEqualTo(SyntheticPeople.generate(500, 42, TODAY));
        assertThat(SyntheticPeople.generate(50, 43, TODAY)).isNotEqualTo(SyntheticPeople.generate(50, 42, TODAY));
    }

    @Test
    void everyoneIsAnAdultWithAUniqueTestAddressAndASyntheticMark(){
        List<Person> people = SyntheticPeople.generate(500, 20261222L, TODAY);

        assertThat(people).extracting(Person::email).doesNotHaveDuplicates().allMatch(email -> email.endsWith("@seed.soulm.test"));
        assertThat(people).extracting(Person::username).doesNotHaveDuplicates().allMatch(name -> name.matches("seed_\\d{3}"));
        assertThat(people).allSatisfy(person -> {
            int age = Period.between(person.birthDate(), TODAY).getYears();
            assertThat(age).isBetween(18, 59);
            assertThat(person.bio()).endsWith(SyntheticPeople.MARK).hasSizeLessThanOrEqualTo(500);
            assertThat(person.latitude()).isBetween(36.0, 42.5);
            assertThat(person.longitude()).isBetween(26.0, 45.0);
        });
    }

    @Test
    void thePeopleAreVaried(){
        List<Person> people = SyntheticPeople.generate(500, 20261222L, TODAY);

        assertThat(people.stream().collect(Collectors.groupingBy(Person::gender, Collectors.counting())))
            .hasEntrySatisfying(Gender.FEMALE, n -> assertThat(n).isBetween(200L, 300L))
            .hasEntrySatisfying(Gender.MALE, n -> assertThat(n).isBetween(200L, 300L));
        assertThat(people.stream().map(Person::status).distinct()).containsExactlyInAnyOrder(Status.values());
        assertThat(people.stream().filter(person -> person.status() == Status.APPROVED).count()).isBetween(400L, 470L);
        assertThat(people.stream().map(Person::completeness).distinct()).hasSize(3);
        assertThat(people.stream().map(Person::photoCount).distinct()).containsExactlyInAnyOrder(0, 1, 2);
        assertThat(people.stream().filter(Person::active).count()).isBetween(300L, 400L);
        assertThat(people.stream().map(Person::city).distinct().count()).isGreaterThanOrEqualTo(5);
        assertThat(people.stream().filter(person -> person.city().startsWith("Istanbul")).count()).as("most live near the E2E members").isGreaterThan(250);
    }
}
