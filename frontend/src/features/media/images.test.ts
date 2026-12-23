import { describe, expect, it } from 'vitest';
import { approvedImages, ownPhotoStatus } from './images';
import { isStoredUpload } from './mediaUrl';

describe('ownPhotoStatus', () => {
  it('tells the owner which photos wait for a moderator or were removed', () => {
    expect(ownPhotoStatus('PENDING')).toBe('Under review');
    expect(ownPhotoStatus('REJECTED')).toBe('Rejected');
    expect(ownPhotoStatus('APPROVED')).toBeNull();
    expect(ownPhotoStatus(null)).toBeNull();
  });
});

describe('approvedImages', () => {
  it('keeps approved and unlabelled images only', () => {
    const images = [
      { id: 1, imageUrl: '/uploads/a.jpg', moderationStatus: 'APPROVED' as const },
      { id: 2, imageUrl: '/uploads/b.jpg', moderationStatus: 'PENDING' as const },
      { id: 3, imageUrl: '/uploads/c.jpg', moderationStatus: null },
    ];
    expect(approvedImages(images).map((image) => image.id)).toEqual([1, 3]);
  });
});

describe('isStoredUpload', () => {
  it('accepts only relative upload URLs with a UUID name', () => {
    expect(isStoredUpload('/uploads/3f2b8c1e-9d4a-4b6e-8f10-2a3b4c5d6e7f.jpg')).toBe(true);
    expect(isStoredUpload('/uploads/3F2B8C1E-9D4A-4B6E-8F10-2A3B4C5D6E7F.PNG')).toBe(true);
  });

  it('refuses foreign, absolute, traversal and other names', () => {
    expect(isStoredUpload('https://tracker.example/pixel.gif')).toBe(false);
    expect(isStoredUpload('http://localhost:8080/uploads/3f2b8c1e-9d4a-4b6e-8f10-2a3b4c5d6e7f.jpg')).toBe(false);
    expect(isStoredUpload('//evil.example/uploads/3f2b8c1e-9d4a-4b6e-8f10-2a3b4c5d6e7f.jpg')).toBe(false);
    expect(isStoredUpload('/uploads/../secret.jpg')).toBe(false);
    expect(isStoredUpload('/uploads/photo.gif')).toBe(false);
    expect(isStoredUpload(null)).toBe(false);
  });
});
