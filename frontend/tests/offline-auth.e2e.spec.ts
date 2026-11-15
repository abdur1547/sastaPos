import { test, expect } from '@playwright/test';

test.describe('Offline-First Authentication Flow', () => {
  test.beforeEach(async ({ page }) => {
    // Navigate to login page
    await page.goto('/auth/login');
  });

  test('renders login form with email and password inputs', async ({ page }) => {
    await expect(page.locator('input[type="email"]')).toBeVisible();
    await expect(page.locator('input[type="password"]')).toBeVisible();
    await expect(page.locator('button[type="submit"]')).toBeVisible();
    await expect(page.locator('button[type="submit"]')).toHaveText(/sign in/i);
  });

  test('validates required fields before submitting', async ({ page }) => {
    const submitButton = page.locator('button[type="submit"]');
    await submitButton.click();

    // Form fields should indicate invalid state
    await expect(page.locator('input[type="email"]')).toHaveAttribute('aria-invalid', 'true');
    await expect(page.locator('input[type="password"]')).toHaveAttribute('aria-invalid', 'true');
  });

  test('shows offline notice when offline without local account', async ({ page }) => {
    // Mock the backend API to simulate offline network error
    await page.route('**/api/auth/login', route => route.abort('connectionrefused'));

    await page.locator('input[type="email"]').fill('unregistered@shop.pk');
    await page.locator('input[type="password"]').fill('Password123!');
    await page.locator('button[type="submit"]').click();

    // The alert should communicate that user is offline or connection failed
    const alert = page.locator('app-form-alert');
    await expect(alert).toBeVisible();
  });

  test('preserves inputs when offline attempt fails', async ({ page }) => {
    await page.route('**/api/auth/login', route => route.abort('failed'));

    await page.locator('input[type="email"]').fill('cashier@store.pk');
    await page.locator('input[type="password"]').fill('CashierPass123!');
    await page.locator('button[type="submit"]').click();

    // Field values should not be cleared on failure
    await expect(page.locator('input[type="email"]')).toHaveValue('cashier@store.pk');
    await expect(page.locator('input[type="password"]')).toHaveValue('CashierPass123!');
  });
});
