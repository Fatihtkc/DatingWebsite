import { devices, expect, test } from '@playwright/test';
import { AYLA, MANAGER } from '../support/accounts';
import { login } from '../support/auth';

// The phone's size, touch and user agent, in whichever browser the project runs (the device's own
// defaultBrowserType would force WebKit, and forcing Chromium here used to hide the other browsers). Firefox has no
// mobile emulation (isMobile), so there it is a phone-sized touch window.
const phone = devices['iPhone 13'];
test.use({
  viewport: phone.viewport,
  screen: phone.screen,
  deviceScaleFactor: phone.deviceScaleFactor,
  userAgent: phone.userAgent,
  hasTouch: phone.hasTouch,
  isMobile: async ({ browserName }, provide) => provide(browserName !== 'firefox'),
});

/** No page may be wider than the screen: horizontal scrolling of the whole page is a layout bug. */
async function expectNoPageOverflow(page: import('@playwright/test').Page) {
  const overflow = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
  expect(overflow).toBeLessThanOrEqual(1);
}

test('the staff menu stays usable on a phone', async ({ page }) => {
  await login(page, MANAGER, /\/manager$/);
  const nav = page.getByRole('navigation', { name: 'Main' });
  // On a phone the menu sits behind a disclosure button (aria-expanded, aria-controls).
  const toggle = page.getByRole('button', { name: 'Menu', exact: true });
  await expect(toggle).toHaveAttribute('aria-expanded', 'false');
  await expect(nav).toBeHidden();
  await expectNoPageOverflow(page);

  // Every item is reachable: open the menu, follow the link, and the menu closes on arrival.
  for (const label of ['Moderators', 'Managers', 'People', 'Photos', 'Complaints', 'Profile']) {
    await toggle.click();
    await expect(nav).toBeVisible();
    await expectNoPageOverflow(page);
    const link = nav.getByRole('link', { name: label });
    await link.click();
    await expect(nav).toBeHidden();
    await expect(toggle).toHaveAttribute('aria-expanded', 'false');
    await expectNoPageOverflow(page);

    // The current page is marked in the menu; Escape closes it and returns focus to the button.
    await toggle.click();
    await expect(link).toHaveAttribute('aria-current', 'page');
    await page.keyboard.press('Escape');
    await expect(nav).toBeHidden();
    await expect(toggle).toBeFocused();
  }
});

test('member pages fit a phone screen', async ({ page }) => {
  await login(page, AYLA, /\/app\/discover$/);
  for (const path of ['/app/discover', '/app/likes', '/app/matches', '/app/profile', '/app/settings', '/app/notifications']) {
    await page.goto(path);
    await expect(page.getByRole('heading', { level: 1 }).first()).toBeVisible();
    await expectNoPageOverflow(page);
    // The tab bar sits at the bottom of the screen, within thumb reach. (A backdrop-filter on the header once made
    // the header its containing block and pulled it up over the logo.)
    const bar = await page.getByRole('navigation', { name: 'Main' }).boundingBox();
    const height = page.viewportSize()?.height ?? 0;
    expect(bar, 'the tab bar is shown').not.toBeNull();
    expect(bar!.y + bar!.height, 'the tab bar ends at the bottom of the screen').toBeGreaterThan(height - 40);
    expect(bar!.y, 'the tab bar starts in the lower part of the screen').toBeGreaterThan(height / 2);
  }
});

test.describe('on a tablet', () => {
  // Portrait iPad Air size: below the 64rem staff breakpoint and the member tab bar breakpoint.
  test.use({ viewport: { width: 820, height: 1180 } });

  test('member and staff pages fit a tablet screen', async ({ page, browser }) => {
    test.slow(); // two accounts sign in, paced under the backend's login limit (e2e/support/auth.ts)
    await login(page, AYLA, /\/app\/discover$/);
    for (const path of ['/app/discover', '/app/matches', '/app/profile', '/app/settings']) {
      await page.goto(path);
      await expect(page.getByRole('heading', { level: 1 }).first()).toBeVisible();
      await expectNoPageOverflow(page);
    }

    const staff = await (await browser.newContext({ viewport: { width: 820, height: 1180 } })).newPage();
    await login(staff, MANAGER, /\/manager$/);
    for (const label of ['Moderators', 'People', 'Complaints']) {
      await staff.getByRole('button', { name: 'Menu', exact: true }).click();
      await staff.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: label }).click();
      await expect(staff.getByRole('heading', { level: 1 }).first()).toBeVisible();
      await expectNoPageOverflow(staff);
    }
    await staff.context().close();
  });
});
