import closing640 from '@/assets/photos/closing-sunset-640.webp';
import closing960 from '@/assets/photos/closing-sunset-960.webp';
import hero640 from '@/assets/photos/hero-dinner-640.webp';
import hero960 from '@/assets/photos/hero-dinner-960.webp';
import login640 from '@/assets/photos/login-coffee-640.webp';
import login960 from '@/assets/photos/login-coffee-960.webp';
import signup640 from '@/assets/photos/signup-sunset-640.webp';
import signup960 from '@/assets/photos/signup-sunset-960.webp';
import story640 from '@/assets/photos/story-cafe-640.webp';
import story960 from '@/assets/photos/story-cafe-960.webp';
import { t } from '@/i18n';
import { cx } from '@/utils/cx';

/*
 * Illustrative stock photos for the public pages (CC0, see src/assets/photos/CREDITS.md). They show models, never
 * members, and wherever one is shown a caption says so. 640 and 960 px wide; the browser picks one from `sizes`.
 */
const PHOTOS = {
  hero: { small: hero640, large: hero960, alt: t('A couple holding hands across a table at dinner') },
  story: { small: story640, large: story960, alt: t('Two people holding hands over coffee and cake in a café') },
  closing: { small: closing640, large: closing960, alt: t('The silhouette of a couple at sunset') },
  login: { small: login640, large: login960, alt: t('A couple laughing over coffee on a sofa outdoors') },
  signup: { small: signup640, large: signup960, alt: t('Two people jumping on a beach at sunset, seen in silhouette') },
} as const;

export type StockPhotoName = keyof typeof PHOTOS;

export const STOCK_PHOTO_NOTE = t('Illustrative stock photo of models, not SoulM members.');

interface StockPhotoProps {
  name: StockPhotoName;
  className?: string;
  /** The image's displayed width, for choosing the file (CSS `sizes` syntax). */
  sizes: string;
  /** Above the fold: load at once with high priority. Everything else loads lazily. */
  priority?: boolean;
  /** Decorative (the text next to it says everything): empty alt. */
  decorative?: boolean;
}

export function StockPhoto({ name, className, sizes, priority = false, decorative = false }: StockPhotoProps) {
  const photo = PHOTOS[name];
  return (
    <img
      className={cx('stock-photo', className)}
      src={photo.large}
      srcSet={`${photo.small} 640w, ${photo.large} 960w`}
      sizes={sizes}
      alt={decorative ? '' : photo.alt}
      width={960}
      height={640}
      loading={priority ? 'eager' : 'lazy'}
      decoding="async"
      // React 18 does not know fetchPriority yet; the lower-case attribute reaches the DOM unchanged.
      {...(priority ? { fetchpriority: 'high' } : {})}
    />
  );
}
