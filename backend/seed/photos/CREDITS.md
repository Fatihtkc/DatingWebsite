# Synthetic seed: profile photos

**Test data only.** These stock photographs are used by the synthetic data seed (`app.seed.*`, run with
`frontend/e2e/stack/stack.ps1 up -Seed`) on throwaway local databases. They show **models in stock photos, not
SoulM members**; every seeded profile says it is a synthetic test profile. They must never be used on a production
database (the seeder refuses one; see the backend notes, "Synthetic seed").

- **Licence:** every photo is **CC0 1.0** (public domain dedication, <https://creativecommons.org/publicdomain/zero/1.0/>),
  from StockSnap, found through the Openverse API on 2026-12-22. Free for any use, attribution not required; the
  photographers are named in `manifest.json` anyway.
- **What the licence does not cover:** CC0 waives the photographer's copyright. StockSnap does not publish model
  releases, so the people shown have not consented to appear on a dating profile. That is why the files are used
  only for local test data and are captioned as synthetic everywhere they appear. (Owner's decision, 2026-12-22,
  after this was pointed out.)
- **Files:** `women/wNN.jpg` (17) and `men/mNN.jpg` (7), 640 x 800 px JPEG (quality 0.82, cropped to 4:5 around the
  centre with Chromium's canvas; no retouching), about 1.6 MB in all. `manifest.json` lists each file with its
  gender, title, photographer, source page and licence; the seeder only uses files listed there.
- **Not hot-linked:** the seeder reads these files from disk and uploads them through the application's own photo
  service, which stores its own re-encoded copies under `uploads/`.
- **Excluded while choosing:** photos without a clearly visible face, with two people, with readable text or a logo,
  and duplicates of the same model.
- **Known gap:** only 7 men's photos, because the Openverse anonymous quota ran out during the search. Each is
  reused by many synthetic men. More can be added: put a CC0 (or similarly free) photo in `women/` or `men/`, add its
  row to `manifest.json`, and run the seed on a fresh database.
