const ownerSlot = 'mingli.tabOwner';
const loginSlot = 'mingli.login';
let persistent = false;
export let tabKey = null;

// 复制标签页也会复制 sessionStorage。只允许一个页面恢复原登录，
// 锁名使用独立随机数，避免把登录标识暴露给其他页面的 locks.query()。
function claim(owner) {
  return new Promise((resolve, reject) => {
    navigator.locks
      .request('mingli.tab.' + owner, { ifAvailable: true }, (lock) => {
        resolve(!!lock);
        if (lock) return new Promise(() => {}); // 页面销毁时由浏览器释放
      })
      .catch(reject);
  });
}

export async function restoreTab() {
  try {
    if (!navigator.locks) return;
    const owner = sessionStorage.getItem(ownerSlot);
    if (owner && (await claim(owner))) {
      tabKey = sessionStorage.getItem(loginSlot);
    } else {
      sessionStorage.removeItem(loginSlot);
      const fresh = crypto.randomUUID();
      if (!(await claim(fresh))) return;
      sessionStorage.setItem(ownerSlot, fresh);
    }
    persistent = true;
  } catch {
    // 浏览器禁用存储或锁时，仅保留当前页面的登录，刷新需重新登录。
    persistent = false;
  }
}

export function withLoginLock(send) {
  // 首次并行登录时，等第一个响应写入共享 Cookie 后再发下一个。
  return persistent ? navigator.locks.request('mingli.login', send) : send();
}

export function setTabKey(key) {
  tabKey = key;
  if (!persistent) return;
  try {
    if (key) sessionStorage.setItem(loginSlot, key);
    else sessionStorage.removeItem(loginSlot);
  } catch {
    // 存储额度耗尽时，本页仍可使用刚取得的登录标识。
    persistent = false;
  }
}
