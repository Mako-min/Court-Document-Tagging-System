import test from 'node:test';
import assert from 'node:assert/strict';

test('复制页不继承账号，退出复制页后原页仍可刷新恢复', async (t) => {
  const held = new Set();
  const locks = {
    async request(name, options, acquire) {
      assert.equal(options.ifAvailable, true);
      if (held.has(name)) return acquire(null);
      held.add(name);
      return acquire({ name });
    },
  };
  t.mock.getter(globalThis, 'navigator', () => ({ locks }));
  const original = new Map();
  let current = original;
  globalThis.sessionStorage = {
    getItem: (key) => current.get(key) ?? null,
    setItem: (key, value) => current.set(key, value),
    removeItem: (key) => current.delete(key),
  };
  t.after(() => delete globalThis.sessionStorage);

  // 不同的模块实例模拟独立页面，复制时浏览器也会复制存储内容。
  const admin = await import('../src/online/tab.js?original');
  await admin.restoreTab();
  admin.setTabKey('admin-key');
  const [owner] = held;
  current = new Map(original);
  const copy = await import('../src/online/tab.js?duplicate');
  await copy.restoreTab();
  assert.equal(copy.tabKey, null);
  assert.equal(held.size, 2);
  assert.ok(![...current.values()].includes('admin-key'));
  copy.setTabKey('other-key');
  copy.setTabKey(null);
  assert.equal(admin.tabKey, 'admin-key');

  current = original;
  held.delete(owner);
  const refreshed = await import('../src/online/tab.js?reload');
  await refreshed.restoreTab();
  assert.equal(refreshed.tabKey, 'admin-key');
});

test('不支持 Web Locks 时，仅在当前页面保留登录', async (t) => {
  t.mock.getter(globalThis, 'navigator', () => ({}));
  const page = await import('../src/online/tab.js?temporary');
  await page.restoreTab();
  await page.withLoginLock(async () => page.setTabKey('temporary-key'));
  assert.equal(page.tabKey, 'temporary-key');
  const refreshed = await import('../src/online/tab.js?temporary-reload');
  await refreshed.restoreTab();
  assert.equal(refreshed.tabKey, null);
});
