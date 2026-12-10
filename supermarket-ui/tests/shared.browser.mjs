import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { readFile, readdir } from 'node:fs/promises';
import { request } from 'node:http';
import { createServer } from 'node:https';
import { resolve } from 'node:path';
import { chromium } from 'playwright';

const origin = new URL(process.env.SHARED_TEST_ORIGIN);
const tls = process.env.SHARED_TEST_TLS_DIR;
const assets = new Map();
const dist = resolve('supermarket-ui/dist/supermarket-ui/browser');
const contentTypes = { js: 'text/javascript', css: 'text/css', html: 'text/html' };
for (const filename of await readdir(dist)) {
  const contentType = contentTypes[filename.split('.').pop()];
  if (contentType) assets.set('/' + filename, { body: await readFile(resolve(dist, filename)), contentType });
}

const proxy = createServer({
  key: await readFile(resolve(tls, 'key.pem')),
  cert: await readFile(resolve(tls, 'cert.pem')),
}, (incoming, outgoing) => {
  const path = new URL(incoming.url, origin).pathname;
  if (!/^\/(?:api\/v1\/|oauth2\/|login(?:\/|$)|logout$)/.test(path)) {
    const asset = assets.get(path) ?? assets.get('/index.html');
    outgoing.writeHead(200, { 'Content-Type': asset.contentType }).end(asset.body);
    return;
  }

  const headers = Object.fromEntries(Object.entries(incoming.headers)
    .filter(([name]) => name !== 'forwarded' && !name.startsWith('x-forwarded-')));
  headers.host = origin.host;
  headers['x-forwarded-host'] = origin.host;
  headers['x-forwarded-port'] = origin.port;
  headers['x-forwarded-proto'] = 'https';
  const upstream = request({
    hostname: '127.0.0.1', port: 8080, method: incoming.method, path: incoming.url, headers,
  }, response => {
    outgoing.writeHead(response.statusCode, response.headers);
    response.pipe(outgoing);
  });
  upstream.on('error', () => outgoing.writeHead(502).end());
  incoming.pipe(upstream);
});
await new Promise((resolveListen, reject) => {
  proxy.once('error', reject);
  proxy.listen(Number(origin.port), origin.hostname, resolveListen);
});
let browser;
try {
  browser = await chromium.launch();
  const admin = await browser.newPage({ ignoreHTTPSErrors: true });
  const shopper = await browser.newPage({ ignoreHTTPSErrors: true });
  const api = path => new URL('/api/v1/' + path, origin).href;
  const status = async (page, path) => (await page.request.get(api(path))).status();

  async function signIn(page, username, password) {
    await page.goto(origin.href);
    const link = page.getByRole('link', { name: 'Sign in' });
    const loginUrl = new URL(await link.getAttribute('href'), origin);
    const started = page.waitForResponse(loginUrl.href);
    await link.click();
    const start = await started;
    assert.equal(start.status(), 302);
    const redirect = new URL(start.headers().location);
    assert.equal(redirect.searchParams.get('redirect_uri'),
      new URL('/login/oauth2/code/supermarket', origin).href);
    await page.locator('#username').fill(username, { timeout: 10_000 });
    await page.locator('#password').fill(password);
    await page.locator('#kc-login').click();
    await page.waitForURL(origin.href);
    await page.getByRole('button', { name: 'Sign out' }).waitFor();
    const response = await page.request.get(api('session'));
    assert.equal(response.status(), 200);
    return response.json();
  }

  assert.equal(await status(shopper, 'products'), 200);
  assert.equal(await status(shopper, 'carts/guest'), 401);

  const adminSession = await signIn(admin, 'store-admin', process.env.SHARED_TEST_ADMIN_PASSWORD);
  const shopperSession = await signIn(shopper, 'shopper', process.env.SHARED_TEST_SHOPPER_PASSWORD);
  assert.equal(adminSession.admin, true);
  assert.equal(shopperSession.admin, false);
  assert.notEqual(adminSession.customerId, shopperSession.customerId);
  assert.equal(await status(shopper, 'carts/' + adminSession.customerId), 403);
  await shopper.goto(new URL('/admin', origin).href);
  await shopper.waitForURL(origin.href);
  assert.equal(await shopper.getByRole('link', { name: 'Admin' }).count(), 0);

  const cookie = (await shopper.context().cookies()).find(cookie => cookie.name === 'XSRF-TOKEN');
  assert.equal(cookie?.secure, true);
  assert.equal(cookie.httpOnly, false);
  const rejected = await shopper.request.post(api('products'), {
    data: {}, headers: { 'X-XSRF-TOKEN': cookie.value },
  });
  assert.equal(rejected.status(), 403);

  const sku = 'SHARED-' + randomUUID();
  await admin.getByRole('link', { name: 'Admin' }).click();
  await admin.getByLabel('Name', { exact: true }).fill('Shared Test Headphones');
  await admin.getByLabel('SKU', { exact: true }).fill(sku);
  await admin.getByLabel('Category', { exact: true }).fill('Audio');
  await admin.getByLabel('Price in INR').fill('10.25');
  const productSaved = admin.waitForResponse(response =>
    response.url() === api('products') && response.request().method() === 'POST');
  await admin.getByRole('button', { name: 'Save product' }).click();
  const productResponse = await productSaved;
  assert.equal(productResponse.status(), 201);
  const { id } = await productResponse.json();

  await admin.getByLabel('Available quantity').fill('1');
  const stockSaved = admin.waitForResponse(response =>
    response.url() === api('stocks') && response.request().method() === 'POST');
  await admin.getByRole('button', { name: 'Create stock' }).click();
  assert.equal((await stockSaved).status(), 201);

  await shopper.getByRole('searchbox', { name: 'Search catalog' }).fill(sku);
  await shopper.getByRole('button', { name: 'Apply filters' }).click();
  const card = shopper.locator('article').filter({ hasText: sku });
  await card.getByRole('button', { name: 'Add to Cart' }).click();
  await card.getByRole('button', { name: 'Increase Shared Test Headphones' }).waitFor();
  await shopper.getByRole('button', { name: /^Cart / }).click();
  const drawer = shopper.getByRole('dialog', { name: 'Your cart' });
  const checkout = shopper.waitForResponse(response =>
    response.url() === api(`carts/${shopperSession.customerId}/checkout`) && response.request().method() === 'POST');
  await drawer.getByRole('button', { name: 'Checkout', exact: true }).click();
  const receipt = await checkout;
  assert.equal(receipt.status(), 200);
  assert.equal((await receipt.json()).totalInr, 10.25);
  const stock = await shopper.request.get(api('stocks/' + id));
  assert.equal((await stock.json()).availableQuantity, 0);
  const cart = await shopper.request.get(api('carts/' + shopperSession.customerId));
  assert.deepEqual((await cart.json()).items, []);

  const internal = await fetch(`${process.env.INVENTORY_SERVICE_URL}/internal/v1/stock-operations/${randomUUID()}`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify([{ productId: id, quantity: 1 }]),
  });
  assert.equal(internal.status, 401);

  await shopper.keyboard.press('Escape');
  await shopper.getByRole('button', { name: 'Sign out' }).click();
  await shopper.getByRole('link', { name: 'Sign in' }).waitFor();
  assert.equal(await status(shopper, 'carts/' + shopperSession.customerId), 401);
  console.log('Shared HTTPS sign-in, admin and cart authorization, checkout, and sign-out passed.');
} finally {
  await browser?.close();
  proxy.close();
}
