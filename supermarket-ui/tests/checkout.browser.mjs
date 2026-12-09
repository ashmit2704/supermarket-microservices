import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { chromium } from 'playwright';

const gateway = 'http://127.0.0.1:8080/api/v1';
const sku = `CI-${randomUUID()}`;
const name = 'Browser Smoke Headphones';
const browser = await chromium.launch();

try {
  const page = await browser.newPage();
  page.setDefaultTimeout(15_000);
  await page.goto('http://127.0.0.1:4200/');
  await page.getByRole('link', { name: 'Admin' }).click();

  await page.getByLabel('Name', { exact: true }).fill(name);
  await page.getByLabel('SKU', { exact: true }).fill(sku);
  await page.getByLabel('Category', { exact: true }).fill('Audio');
  await page.getByLabel('Price in INR').fill('10.25');

  const productSaved = page.waitForResponse(response =>
    response.url() === `${gateway}/products` && response.request().method() === 'POST');
  await page.getByRole('button', { name: 'Save product' }).click();
  const productResponse = await productSaved;
  assert.equal(productResponse.status(), 201);
  const { id } = await productResponse.json();

  await page.getByLabel('Available quantity').fill('1');
  const stockSaved = page.waitForResponse(response =>
    response.url() === `${gateway}/stocks` && response.request().method() === 'POST');
  await page.getByRole('button', { name: 'Create stock' }).click();
  assert.equal((await stockSaved).status(), 201);

  await page.getByRole('link', { name: 'Shop' }).click();
  await page.getByRole('searchbox', { name: 'Search catalog' }).fill(sku);
  await page.getByRole('button', { name: 'Apply filters' }).click();
  const card = page.locator('article').filter({ hasText: sku });
  await card.getByRole('button', { name: 'Add to Cart' }).click();
  const plus = card.getByRole('button', { name: `Increase ${name}` });
  await plus.waitFor();
  assert.equal(await plus.isDisabled(), true, 'The inline stepper must respect available stock');

  await page.getByRole('button', { name: /^Cart / }).click();
  const drawer = page.getByRole('dialog', { name: 'Your cart' });
  await drawer.getByText('₹10.25', { exact: true }).waitFor();

  let originalKey;
  let originalReceipt;
  // Commit the first request at the gateway and simulate a lost response at the browser.
  const loseCheckoutResponse = async route => {
    if (route.request().method() !== 'POST') return route.continue();
    originalKey = await route.request().headerValue('idempotency-key');
    const committed = await route.fetch();
    if (committed.ok()) originalReceipt = await committed.json();
    await route.abort('failed');
  };
  await page.route('**/checkout', loseCheckoutResponse);
  await drawer.getByRole('button', { name: 'Checkout', exact: true }).click();
  await drawer.getByText(/Checkout could not be confirmed/).waitFor();
  assert.match(originalKey, /^[0-9a-f-]{36}$/i);
  assert.equal(originalReceipt?.totalInr, 10.25);
  await page.unroute('**/checkout', loseCheckoutResponse);

  await page.reload();
  await page.getByRole('button', { name: /^Cart / }).click();
  const replayed = page.waitForResponse(response =>
    response.url().endsWith('/checkout') && response.request().method() === 'POST');
  await drawer.getByRole('button', { name: 'Retry checkout' }).click();
  const replay = await replayed;
  assert.equal(await replay.request().headerValue('idempotency-key'), originalKey);
  assert.equal(replay.status(), 200);
  assert.deepEqual(await replay.json(), originalReceipt);
  await drawer.getByRole('heading', { name: 'Order confirmed' }).waitFor();

  const stock = await page.request.get(`${gateway}/stocks/${id}`);
  assert.equal(stock.status(), 200);
  assert.equal((await stock.json()).availableQuantity, 0);
  const cart = await page.request.get(replay.url().replace(/\/checkout$/, ''));
  assert.deepEqual((await cart.json()).items, []);

  await drawer.getByRole('button', { name: 'Close cart' }).click();
  await page.getByRole('link', { name: 'Admin' }).click();
  await page.getByRole('searchbox', { name: 'Search catalog' }).fill(sku);
  await page.getByRole('button', { name: 'Search', exact: true }).click();
  await page.getByRole('button', { name: `Edit ${name}` }).click();

  page.once('dialog', dialog => dialog.accept());
  await page.getByRole('button', { name: 'Delete stock' }).click();
  await page.getByText('Stock deleted.').waitFor();
  page.once('dialog', dialog => dialog.accept());
  await page.getByRole('button', { name: 'Delete product' }).click();
  await page.getByText('Product deleted.').waitFor();
  console.log('Browser checkout, recovery and admin cleanup passed');
} finally {
  await browser.close();
}
