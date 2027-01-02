import { afterEach, describe, expect, it, vi } from 'vitest';
import { http } from '@/api/axiosInstance';
import { buildStaffPayload, fireStaff, getStaff, hireStaff, listStaff, updateStaff, updateUserAccountFlags } from './staffApi';

const VALUES = {
  firstName: ' Ada ',
  lastName: 'Staff',
  email: ' Ada@Example.TEST ',
  phone: '+90 555-111 2233',
  birthDate: '',
  startDate: '2026-01-05',
  password: 'Password12345',
};

async function jsonPart(body: FormData): Promise<unknown> {
  const part = body.get('data');
  expect(part).toBeInstanceOf(Blob);
  expect((part as Blob).type).toBe('application/json');
  // jsdom Blobs have no text(); FileReader reads them.
  const text = await new Promise<string>((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result));
    reader.onerror = () => reject(reader.error);
    reader.readAsText(part as Blob);
  });
  return JSON.parse(text);
}

describe('staff account API (ManagerController)', () => {
  afterEach(() => vi.restoreAllMocks());

  it('lists and reads each kind from its own path', async () => {
    const get = vi.spyOn(http, 'get').mockResolvedValue({ data: { content: [] } });

    await listStaff('moderator', { page: 0, size: 20 });
    await listStaff('manager', { page: 1, size: 20 });
    await getStaff('moderator', 4);
    await getStaff('manager', 5);

    expect(get.mock.calls.map((call) => call[0])).toEqual(['/api/admin/moderators', '/api/admin/managers', '/api/admin/moderators/4', '/api/admin/managers/5']);
  });

  it('builds the DTO: trimmed, lower-cased e-mail, compact phone, empty date as null, password only when hiring', () => {
    expect(buildStaffPayload(VALUES, 'create')).toEqual({
      firstName: 'Ada',
      lastName: 'Staff',
      email: 'ada@example.test',
      phone: '+905551112233',
      birthDate: null,
      startDate: '2026-01-05',
      password: 'Password12345',
    });
    expect(buildStaffPayload(VALUES, 'update')).not.toHaveProperty('password');
  });

  it('hires with a multipart body: a JSON part named data and the photo as image', async () => {
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: { id: 9 } });
    const photo = new File(['x'], 'me.png', { type: 'image/png' });

    await hireStaff('moderator', VALUES, photo);

    const [path, body] = post.mock.calls[0] ?? [];
    expect(path).toBe('/api/admin/moderators');
    const form = body as FormData;
    expect(await jsonPart(form)).toMatchObject({ email: 'ada@example.test', password: 'Password12345' });
    expect(form.get('image')).toBe(photo);
  });

  it('updates with PUT and without a password or image when none is chosen', async () => {
    const put = vi.spyOn(http, 'put').mockResolvedValue({ data: { id: 3 } });

    await updateStaff('manager', 3, VALUES, null);

    const [path, body] = put.mock.calls[0] ?? [];
    expect(path).toBe('/api/admin/managers/3');
    const form = body as FormData;
    expect(await jsonPart(form)).not.toHaveProperty('password');
    expect(form.has('image')).toBe(false);
  });

  it('fires with DELETE on the kind path', async () => {
    const del = vi.spyOn(http, 'delete').mockResolvedValue({ status: 204 });

    await fireStaff('manager', 7);

    expect(del).toHaveBeenCalledWith('/api/admin/managers/7', { signal: undefined });
  });

  it('sends all four account flags to PUT /api/admin/users/{id}', async () => {
    const put = vi.spyOn(http, 'put').mockResolvedValue({ data: { id: 12 } });

    await updateUserAccountFlags(12, { approved: true, banned: false, confirmed: true, personalityScore: 3 });

    expect(put).toHaveBeenCalledWith('/api/admin/users/12', { approved: true, banned: false, confirmed: true, personalityScore: 3 }, { signal: undefined });
  });
});
