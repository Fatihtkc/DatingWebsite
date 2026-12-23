import type { ImageDto } from './social';
import type { Alcohol, BodyType, Diet, Gender, RelationshipType, Smoking } from './enums';

/**
 * Body of POST /api/users/signup (UserCreateDTO). Optional properties are omitted when empty:
 * Jackson rejects "" for enums and numbers.
 */
export interface UserCreateRequest {
  username: string; // 3-30
  firstName: string; // 2-50
  lastName: string; // 2-50
  email: string; // valid, <=254
  password: string; // 12-128, upper + lower + digit
  birthDate?: string | undefined; // ISO yyyy-MM-dd; required, 18 to 120 years ago (server @Adult, Phase 6a); never changes after signup
  gender: Gender; // required
  height?: number | undefined; // 50-250
  location?: string | undefined; // <=500
  shorterBio?: string | undefined; // <=500
  hobbies?: string | undefined; // <=1000
  favoriteMusic?: string | undefined; // <=200
  weekendPlans?: string | undefined; // <=500
  bodyType?: BodyType | undefined;
  relationshipType?: RelationshipType | undefined;
  agePreference?: string | undefined; // free text, <=500
  distancePreference?: string | undefined; // free text, <=500
  smoke?: Smoking | undefined;
  alcohol?: Alcohol | undefined;
  diet?: Diet | undefined;
  latitude: number; // required, -90..90
  longitude: number; // required, -180..180
}

/**
 * PublicProfileDTO: a member as other members see them (Phase 6a). `age` is completed years, computed by the
 * server on every read; there is NO date of birth. Returned by GET /api/users/{id} (for members), likes,
 * matches, blocks and /profiles. `images` holds approved images only.
 */
export interface PublicProfile {
  id: number;
  username: string;
  firstName: string | null;
  lastName: string | null;
  age: number | null;
  gender: Gender | null;
  height: number | null;
  bodyType: BodyType | null;
  location: string | null;
  relationshipType: RelationshipType | null;
  alcohol: Alcohol | null;
  smoke: Smoking | null;
  diet: Diet | null;
  shorterBio: string | null;
  hobbies: string | null;
  favoriteMusic: string | null;
  weekendPlans: string | null;
  images: ImageDto[] | null;
}

/**
 * UserProfileDTO: the full profile, for its owner (GET /api/users/profile, PUT /api/users/profile/{id}) and for
 * staff (GET /api/users/{id}). Adds the date of birth, which can't be changed after signup.
 */
export interface UserProfile extends PublicProfile {
  birthDate: string | null;
}

/**
 * Body of PUT /api/users/profile/{id} (UserUpdateDTO). The server OVERWRITES every field with what is
 * sent, so anything left out becomes null. It carries no coordinates: the location changes only through
 * PUT /api/users/me/location. `username` is in the DTO but ignored by the service, so it is not sent.
 */
export interface UserUpdateRequest {
  firstName?: string | undefined;
  lastName?: string | undefined;
  birthDate?: string | undefined;
  gender?: Gender | undefined;
  height?: number | undefined;
  bodyType?: BodyType | undefined;
  location?: string | undefined;
  relationshipType?: RelationshipType | undefined;
  agePreference?: string | undefined;
  distancePreference?: string | undefined;
  smoke?: Smoking | undefined;
  alcohol?: Alcohol | undefined;
  diet?: Diet | undefined;
  shorterBio?: string | undefined;
  hobbies?: string | undefined;
  favoriteMusic?: string | undefined;
  weekendPlans?: string | undefined;
}
