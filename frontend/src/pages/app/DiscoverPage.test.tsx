import { afterEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http } from '@/api/axiosInstance';
import { page, renderWithProviders } from '@/test/renderWithProviders';
import { Role } from '@/types/enums';
import type { NearbyUser } from '@/types/social';
import { DiscoverPage, SEARCH_DELAY_MS } from './DiscoverPage';

/** F10: Discover sends its filters to the server instead of filtering what was loaded. */
describe('DiscoverPage filters', () => {
  afterEach(() => vi.restoreAllMocks());

  function nearbyCalls(get: { mock: { calls: unknown[][] } }) {
    return get.mock.calls.filter(([url]) => url === '/api/users/nearby').map(([, config]) => (config as { params: Record<string, unknown> }).params);
  }

  it('asks the server again with the chosen filters, and leaves out ages it would refuse', async () => {
    const get = vi.spyOn(http, 'get').mockImplementation(async (url: string) => {
      if (url === '/api/users/nearby') return { data: page([]) };
      throw new Error(`unexpected GET ${url}`);
    });
    renderWithProviders(<DiscoverPage />, { role: Role.USER, userId: 1 });
    await waitFor(() => expect(nearbyCalls(get)).toHaveLength(1));
    expect(nearbyCalls(get)[0]).not.toHaveProperty('gender');

    await userEvent.selectOptions(screen.getByLabelText('Gender'), 'FEMALE');
    await userEvent.type(screen.getByLabelText('Youngest'), '25');

    await waitFor(() => expect(nearbyCalls(get).at(-1)).toMatchObject({ gender: 'FEMALE', minAge: 25, distanceKm: 50 }));

    await userEvent.type(screen.getByLabelText('Oldest'), '20');
    expect(await screen.findByText('The youngest age is above the oldest.')).toBeInTheDocument();
    await waitFor(() => {
      const last = nearbyCalls(get).at(-1);
      expect(last).toMatchObject({ gender: 'FEMALE' });
      expect(last).not.toHaveProperty('minAge');
      expect(last).not.toHaveProperty('maxAge');
    });
  });
});

/**
 * The distance slider used to search on every 1 km step, so a few drags reached the nearby endpoint's limit of 30
 * requests per minute (429). The distance and the filters are now searched once they have been still for
 * SEARCH_DELAY_MS (or at once when the slider is released), and only the newest search is ever shown.
 */
describe('DiscoverPage distance slider', () => {
  afterEach(() => {
    vi.restoreAllMocks();
    window.localStorage.clear();
  });

  function person(id: number, firstName: string): NearbyUser {
    return {
      id, username: `p${id}`, firstName, lastName: null, age: 30, gender: 'FEMALE', height: null, bodyType: null, location: null,
      distance: 3, relationshipType: 'FRIENDSHIP', alcohol: null, smoke: null, diet: null, shorterBio: null, hobbies: null,
      favoriteMusic: null, weekendPlans: null, images: [],
    };
  }

  function nearbyCalls(get: { mock: { calls: unknown[][] } }) {
    return get.mock.calls.filter(([url]) => url === '/api/users/nearby').map(([, config]) => (config as { params: Record<string, unknown> }).params);
  }

  function mockNearby(answer: (params: Record<string, unknown>) => Promise<unknown> | unknown) {
    return vi.spyOn(http, 'get').mockImplementation(async (url: string, config?: { params?: unknown }) => {
      if (url === '/api/users/nearby') return { data: await answer((config?.params ?? {}) as Record<string, unknown>) };
      if (/^\/api\/users\/\d+\/images$/.test(url)) return { data: [] };
      throw new Error(`unexpected GET ${url}`);
    });
  }

  const pause = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms));

  it('shows each value at once but searches only the last one of a quick drag', async () => {
    const get = mockNearby(() => page([]));
    renderWithProviders(<DiscoverPage />, { role: Role.USER, userId: 1 });
    await waitFor(() => expect(nearbyCalls(get)).toHaveLength(1));

    const slider = screen.getByRole('slider', { name: /distance/i });
    for (let km = 51; km <= 90; km++) fireEvent.change(slider, { target: { value: String(km) } });
    expect(screen.getByText('up to 90 km')).toBeInTheDocument();
    expect(nearbyCalls(get)).toHaveLength(1);

    await waitFor(() => expect(nearbyCalls(get)).toHaveLength(2));
    expect(nearbyCalls(get)[1]).toMatchObject({ distanceKm: 90, page: 0 });
    await pause(SEARCH_DELAY_MS + 200);
    expect(nearbyCalls(get)).toHaveLength(2);
    expect(window.localStorage.getItem('soulm.discover.distanceKm')).toBe('90');
  });

  it('stays far below the rate limit over a minute of dragging back and forth, and never asks twice for one value', async () => {
    const get = mockNearby(() => page([]));
    renderWithProviders(<DiscoverPage />, { role: Role.USER, userId: 1 });
    await waitFor(() => expect(nearbyCalls(get)).toHaveLength(1));
    const slider = screen.getByRole('slider', { name: /distance/i });

    // Ten drags of 50 steps each, a short pause between them as a hand would make.
    for (let drag = 0; drag < 10; drag++) {
      const values = drag % 2 === 0 ? [...Array(50).keys()].map((i) => 51 + i) : [...Array(50).keys()].map((i) => 99 - i);
      for (const km of values) fireEvent.change(slider, { target: { value: String(km) } });
      await pause(50);
    }
    await pause(SEARCH_DELAY_MS + 200);

    const calls = nearbyCalls(get);
    expect(calls.length).toBeLessThanOrEqual(2); // the first load and the final value: 500 steps, not 500 requests
    expect(calls.at(-1)).toMatchObject({ distanceKm: 50 });
    // Back to the first value: already searched, so nothing is sent at all.
    expect(calls).toHaveLength(1);
  });

  it('sends the released value at once', async () => {
    const get = mockNearby(() => page([]));
    renderWithProviders(<DiscoverPage />, { role: Role.USER, userId: 1 });
    await waitFor(() => expect(nearbyCalls(get)).toHaveLength(1));

    const slider = screen.getByRole('slider', { name: /distance/i });
    fireEvent.change(slider, { target: { value: '12' } });
    fireEvent.pointerUp(slider);
    await waitFor(() => expect(nearbyCalls(get).at(-1)).toMatchObject({ distanceKm: 12 }));
  });

  it('never lets a late answer for an older distance replace the newer one', async () => {
    let releaseOld: (value: unknown) => void = () => {};
    const get = mockNearby((params) => {
      if (params.distanceKm === 20) return new Promise((resolve) => { releaseOld = resolve; });
      if (params.distanceKm === 80) return page([person(8, 'Newer')]);
      return page([person(5, 'First')]);
    });
    renderWithProviders(<DiscoverPage />, { role: Role.USER, userId: 1 });
    expect(await screen.findByRole('heading', { name: /First/ })).toBeInTheDocument();

    const slider = screen.getByRole('slider', { name: /distance/i });
    fireEvent.change(slider, { target: { value: '20' } });
    fireEvent.pointerUp(slider);
    await waitFor(() => expect(nearbyCalls(get).at(-1)).toMatchObject({ distanceKm: 20 }));
    fireEvent.change(slider, { target: { value: '80' } });
    fireEvent.pointerUp(slider);
    expect(await screen.findByRole('heading', { name: /Newer/ })).toBeInTheDocument();

    releaseOld(page([person(2, 'Older')]));
    await pause(50);
    expect(screen.getByRole('heading', { name: /Newer/ })).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: /Older/ })).not.toBeInTheDocument();
  });

  it('searches the distance together with the other filters', async () => {
    const get = mockNearby(() => page([]));
    renderWithProviders(<DiscoverPage />, { role: Role.USER, userId: 1 });
    await waitFor(() => expect(nearbyCalls(get)).toHaveLength(1));

    await userEvent.selectOptions(screen.getByLabelText('Gender'), 'MALE');
    fireEvent.change(screen.getByRole('slider', { name: /distance/i }), { target: { value: '25' } });

    await waitFor(() => expect(nearbyCalls(get).at(-1)).toMatchObject({ distanceKm: 25, gender: 'MALE' }));
    await pause(SEARCH_DELAY_MS + 200);
    expect(nearbyCalls(get)).toHaveLength(2); // one search for both changes
  });

  it('sends nothing after leaving the page with a change still waiting', async () => {
    const get = mockNearby(() => page([]));
    const view = renderWithProviders(<DiscoverPage />, { role: Role.USER, userId: 1 });
    await waitFor(() => expect(nearbyCalls(get)).toHaveLength(1));

    fireEvent.change(screen.getByRole('slider', { name: /distance/i }), { target: { value: '33' } });
    view.unmount();
    await pause(SEARCH_DELAY_MS + 200);
    expect(nearbyCalls(get)).toHaveLength(1);
  });
});

describe('DiscoverPage search settings on small screens', () => {
  afterEach(() => vi.restoreAllMocks());

  it('folds the settings behind a summary that says what is set', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: page([]) });
    renderWithProviders(<DiscoverPage />, { role: Role.USER, userId: 1 });

    const toggle = screen.getByRole('button', { name: /search settings/i });
    expect(toggle).toHaveAttribute('aria-expanded', 'false');
    expect(toggle).toHaveAttribute('aria-controls', 'discover-settings');
    expect(toggle).toHaveTextContent('50 km');

    await userEvent.click(toggle);
    expect(toggle).toHaveAttribute('aria-expanded', 'true');
    await userEvent.selectOptions(screen.getByLabelText('Gender'), 'FEMALE');
    expect(toggle).toHaveTextContent('50 km · filters on');
  });
});
