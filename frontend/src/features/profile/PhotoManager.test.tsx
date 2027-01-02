import { afterEach, describe, expect, it, vi } from 'vitest';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http } from '@/api/axiosInstance';
import { renderWithProviders } from '@/test/renderWithProviders';
import { Role } from '@/types/enums';
import { PhotoManager } from './PhotoManager';

const photo = (id: number, extra = {}) => ({ id, imageUrl: `/uploads/${id}.jpg`, moderationStatus: 'APPROVED', rejectionReason: null, ...extra });

function show(photos: unknown[]) {
  vi.spyOn(http, 'get').mockResolvedValue({ data: photos });
  renderWithProviders(<PhotoManager userId={3} />, { role: Role.USER, userId: 3 });
}

const PNG = new File(['x'], 'new.png', { type: 'image/png' });

describe('PhotoManager', () => {
  afterEach(() => vi.restoreAllMocks());

  it('makes another photo the main one by sending the whole order', async () => {
    show([photo(1), photo(2), photo(3)]);
    const put = vi.spyOn(http, 'put').mockResolvedValue({ data: [photo(3), photo(1), photo(2)] });

    await userEvent.click(await screen.findByRole('button', { name: 'Make photo 3 the main photo' }));
    await waitFor(() => expect(put).toHaveBeenCalledWith('/api/users/me/images/order', { imageIds: [3, 1, 2] }, expect.anything()));
  });

  it('moves a photo one place and cannot move past the ends', async () => {
    show([photo(1), photo(2)]);
    const put = vi.spyOn(http, 'put').mockResolvedValue({ data: [photo(2), photo(1)] });

    expect(await screen.findByRole('button', { name: 'Move photo 1 earlier' })).toBeDisabled();
    expect(screen.getByRole('button', { name: 'Move photo 2 later' })).toBeDisabled();
    await userEvent.click(screen.getByRole('button', { name: 'Move photo 1 later' }));
    await waitFor(() => expect(put).toHaveBeenCalledWith('/api/users/me/images/order', { imageIds: [2, 1] }, expect.anything()));
  });

  it('deletes one photo after a confirmation and says why another was rejected', async () => {
    show([photo(1), photo(2, { imageUrl: null, moderationStatus: 'REJECTED', rejectionReason: 'LOW_QUALITY' })]);
    const del = vi.spyOn(http, 'delete').mockResolvedValue({ data: undefined });

    expect(await screen.findByText('Too blurry, dark or small')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Delete photo 2' }));
    expect(del).not.toHaveBeenCalled();
    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Delete photo' }));
    await waitFor(() => expect(del).toHaveBeenCalledWith('/api/users/me/images/2', expect.anything()));
  });

  it('adds only as many photos as there is room for', async () => {
    vi.stubGlobal('URL', Object.assign(URL, { createObjectURL: () => 'blob:x', revokeObjectURL: () => undefined }));
    show(Array.from({ length: 9 }, (_, i) => photo(i + 1)));
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: { accepted: [photo(10)], rejected: [] } });

    await screen.findByRole('button', { name: 'Delete photo 9' });
    await userEvent.upload(screen.getByLabelText('Choose photos to add'), [PNG, PNG]);
    expect(screen.getByText('You can add 1 more.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Add 2 photos' })).toBeDisabled();

    await userEvent.click(screen.getByRole('button', { name: 'Remove photo 2' }));
    await userEvent.click(screen.getByRole('button', { name: 'Add photo' }));
    await waitFor(() => expect(post).toHaveBeenCalledWith('/api/users/me/images', expect.any(FormData), expect.anything()));
    expect(await screen.findByText('1 photo was added.')).toBeInTheDocument();
  });
});
