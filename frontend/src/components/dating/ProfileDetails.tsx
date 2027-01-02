import {
  ALCOHOL_OPTIONS,
  BODY_TYPE_OPTIONS,
  DIET_OPTIONS,
  GENDER_OPTIONS,
  optionLabel,
  RELATIONSHIP_OPTIONS,
  SMOKING_OPTIONS,
} from '@/features/profile/options';
import { t } from '@/i18n';
import type { PublicProfile } from '@/types/user';

type Fact = readonly [label: string, value: string | null];

function FactList({ title, facts }: { title: string; facts: readonly Fact[] }) {
  const present = facts.filter((fact): fact is readonly [string, string] => fact[1] !== null && fact[1] !== '');
  if (present.length === 0) return null;
  return (
    <section className="profile__section" aria-labelledby={`section-${title}`}>
      <h2 id={`section-${title}`} className="profile__heading">
        {title}
      </h2>
      <dl className="facts">
        {present.map(([label, value]) => (
          <div key={label} className="facts__row">
            <dt>{label}</dt>
            <dd>{value}</dd>
          </div>
        ))}
      </dl>
    </section>
  );
}

/** The descriptive part of a profile, shared by other people's profiles, your own, and the moderator view. */
export function ProfileDetails({ profile }: { profile: PublicProfile }) {
  return (
    <>
      {profile.shorterBio && (
        <section className="profile__section" aria-labelledby="section-about">
          <h2 id="section-about" className="profile__heading">
            {t('About')}
          </h2>
          <p>{profile.shorterBio}</p>
        </section>
      )}
      <FactList
        title={t('Basics')}
        facts={[
          [t('Gender'), optionLabel(GENDER_OPTIONS, profile.gender)],
          [t('Height'), profile.height ? `${profile.height} cm` : null],
          [t('Body type'), optionLabel(BODY_TYPE_OPTIONS, profile.bodyType)],
          [t('Looking for'), optionLabel(RELATIONSHIP_OPTIONS, profile.relationshipType)],
        ]}
      />
      <FactList
        title={t('Lifestyle')}
        facts={[
          [t('Smoking'), optionLabel(SMOKING_OPTIONS, profile.smoke)],
          [t('Alcohol'), optionLabel(ALCOHOL_OPTIONS, profile.alcohol)],
          [t('Diet'), optionLabel(DIET_OPTIONS, profile.diet)],
        ]}
      />
      <FactList
        title={t('Interests')}
        facts={[
          [t('Hobbies'), profile.hobbies],
          [t('Favourite music'), profile.favoriteMusic],
          [t('Typical weekend'), profile.weekendPlans],
        ]}
      />
    </>
  );
}
