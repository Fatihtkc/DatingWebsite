import type { ReactElement } from 'react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { vi } from 'vitest';
import { AuthContext, type AuthContextValue } from '@/features/auth/authContext';
import type { Role } from '@/types/enums';

/**
 * Renders a component as the app would: a fresh QueryClient (no retries, so errors show at once), a router and
 * a signed-in session of the given role. HTTP is mocked per test with vi.spyOn(http, …), like the API tests.
 */
export function renderWithProviders(ui: ReactElement, { role, userId = 1, path = '/' }: { role: Role; userId?: number; path?: string }) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  const auth: AuthContextValue = {
    state: { status: 'authenticated', session: { userId, role, accountName: `${role.toLowerCase()}@example.test` } },
    signIn: vi.fn(),
    signOut: vi.fn(async () => {}),
    retry: vi.fn(),
  };
  return render(
    <QueryClientProvider client={queryClient}>
      <AuthContext.Provider value={auth}>
        <MemoryRouter initialEntries={[path]}>{ui}</MemoryRouter>
      </AuthContext.Provider>
    </QueryClientProvider>,
  );
}

/** A Spring Page<T> as the backend sends it. */
export function page<T>(content: T[]) {
  return { content, totalElements: content.length, totalPages: 1, number: 0, size: 20, first: true, last: true, numberOfElements: content.length, empty: content.length === 0 };
}
