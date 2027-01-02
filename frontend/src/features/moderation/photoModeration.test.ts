import { afterEach, describe, expect, it, vi } from 'vitest';
import { http } from '@/api/axiosInstance';
import { ApiError } from '@/api/errors';
import { reportChatPhoto } from '@/features/reports/reportApi';
import { page } from '@/test/renderWithProviders';
import { approveImage, listComplaints, listPhotoReviews, rejectImage } from './moderationApi';

/** V14 API contracts: photo decisions, the review history, complaint categories and chat photo reports. */

const review = {
  id: 1,
  imageId: 12,
  imageUrl: '/uploads/a.jpg',
  user: { id: 3, username: 'ayla', firstName: 'Ayla' },
  previousStatus: 'PENDING',
  decision: 'APPROVED',
  reviewer: { type: 'MODERATOR', id: 9, name: 'Mia Mod' },
  reviewedAt: '2026-12-21T10:00:00',
};

describe('photo moderation API (V14)', () => {
  afterEach(() => vi.restoreAllMocks());

  it('approves without a body and rejects with a reason', async () => {
    const put = vi.spyOn(http, 'put').mockResolvedValue({ data: undefined });

    await approveImage(12);
    await rejectImage(13, 'NUDITY');

    expect(put).toHaveBeenNthCalledWith(1, '/api/moderation/images/12/approve', null, expect.anything());
    expect(put).toHaveBeenNthCalledWith(2, '/api/moderation/images/13/reject', { reason: 'NUDITY' }, expect.anything());
  });

  it('reads the review history, optionally for one photo', async () => {
    const get = vi.spyOn(http, 'get').mockResolvedValue({ data: page([review, { ...review, id: 2, imageUrl: null, reviewer: { type: 'MODERATOR', id: 9 } }]) });

    const result = await listPhotoReviews({ page: 0, size: 20, imageId: 12 });

    expect(get).toHaveBeenCalledWith('/api/moderation/image-reviews', expect.objectContaining({ params: { page: 0, size: 20, imageId: 12 } }));
    expect(result.content[0]).toMatchObject({ decision: 'APPROVED', reviewer: { type: 'MODERATOR', id: 9, name: 'Mia Mod' } });
    expect(result.content[1]).toMatchObject({ imageUrl: null, reviewer: { name: null } });
  });

  it('refuses a history entry it does not understand', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: page([{ ...review, decision: 'MAYBE' }]) });

    await expect(listPhotoReviews({ page: 0, size: 20 })).rejects.toBeInstanceOf(ApiError);
  });

  it('asks for one category of complaints', async () => {
    const get = vi.spyOn(http, 'get').mockResolvedValue({ data: page([]) });

    await listComplaints({ page: 0, size: 20, category: 'CHAT_PHOTO' });

    expect(get).toHaveBeenCalledWith('/api/complaints', expect.objectContaining({ params: { page: 0, size: 20, category: 'CHAT_PHOTO' } }));
  });

  it('reports a chat photo, sending no reason when none was written', async () => {
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: {} });

    await reportChatPhoto(77, 501, '   ');
    await reportChatPhoto(77, 502, '  rude  ');

    expect(post).toHaveBeenNthCalledWith(1, '/api/complaints/chat-photo', { conversationId: 77, messageId: 501, reason: null }, expect.anything());
    expect(post).toHaveBeenNthCalledWith(2, '/api/complaints/chat-photo', { conversationId: 77, messageId: 502, reason: 'rude' }, expect.anything());
  });
});
