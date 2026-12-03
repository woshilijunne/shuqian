// 枢签签到/余额脚本回归测试：直接跑源码里那份 JS（从 CheckinScripts.java 还原）
const assert = require('node:assert/strict');
const vm = require('node:vm');
const path = require('node:path');
const { extract } = require('./extract.cjs');

const fs = require('node:fs');
// 本地 PC 与手机源码包都能跑：优先环境变量，再找 PC 构建目录，最后找源码包内相对路径。
function srcPath(name) {
  const candidates = [
    process.env.SHUQIAN_SRC && path.join(process.env.SHUQIAN_SRC, name),
    process.env.SHUQIAN_JAVA && name === 'CheckinScripts.java' ? process.env.SHUQIAN_JAVA : null,
    'C:/sqbuild/proj/src/src/com/checkin/hub/' + name,
    path.resolve(__dirname, '../src/com/checkin/hub/' + name),
    path.resolve(__dirname, '../proj/src/src/com/checkin/hub/' + name),
  ].filter(Boolean);
  return candidates.find(p => fs.existsSync(p)) || candidates[0];
}
const JAVA = srcPath('CheckinScripts.java');
const raw = extract(JAVA);

const scripts = {
  dom: raw.domCheckin.js.replace(/__VAR__/g, 'window.__result'),
  probe: raw.domProbe.js.replace(/__VAR__/g, 'window.__result'),
  api: raw.apiPost.js
    .replace(/__VAR__/g, 'window.__result')
    .replace(/__ARG0__/g, JSON.stringify('https://example.com'))
    .replace(/__ARG1__/g, JSON.stringify('/api/v1/user/checkin')),
  balance: raw.readBalance.js
    .replace(/__VAR__/g, 'window.__result')
    .replace(/__ARG0__/g, JSON.stringify(''))
    .replace(/__ARG1__/g, JSON.stringify('')),  netHook: raw.netHook.js,
  learn: raw.learnSpec.js.replace(/__VAR__/g, 'window.__result'),
};

/** apiCallEx 的 spec 是运行时拼进去的，每次调用重新代入 */
function apiExScript(spec, expectedUrl) {
  return raw.apiCallEx.js
    .replace(/__VAR__/g, 'window.__result')
    .replace(/__ARG0__/g, JSON.stringify(JSON.stringify(spec)))
    .replace(/__ARG1__/g, JSON.stringify(expectedUrl));
}

let pass = 0;
const fails = [];
function ok(name, fn) {
  try { fn(); pass++; console.log('  PASS  ' + name); }
  catch (e) { fails.push({ name, msg: e.message }); console.log('  FAIL  ' + name + '  →  ' + e.message); }
}
async function okAsync(name, fn) {
  try { await fn(); pass++; console.log('  PASS  ' + name); }
  catch (e) { fails.push({ name, msg: e.message }); console.log('  FAIL  ' + name + '  →  ' + e.message); }
}

// ---------- API 签到 ----------
function makeStorage({ user = '{"id":12}', token = null } = {}) {
  const userKeys = ['user', 'userInfo', 'currentUser'];
  const tokenKeys = ['auth_token', 'access_token', 'token', 'authToken', 'jwt', 'id_token'];
  return {
    getItem(k) {
      if (tokenKeys.includes(k)) return token;
      if (userKeys.includes(k)) return user;
      return null;
    },
  };
}

async function api(data, { origin = 'https://example.com', httpOk = true, error = false, token = null, status = 401 } = {}) {
  let calls = 0, lastHeaders = null;
  const ctx = {
    window: {}, location: { origin }, URL, AbortController,
    setTimeout: () => 1, clearTimeout() {},
    localStorage: makeStorage({ token }),
    fetch: async (p, options) => {
      calls++;
      lastHeaders = options.headers;
      assert.equal(p, '/api/v1/user/checkin');
      assert.equal(options.method, 'POST');
      assert.equal(options.redirect, 'error');
      assert.equal(options.headers['New-Api-User'], '12');
      if (error) throw new Error('offline');
      return { ok: httpOk, status, text: async () => JSON.stringify(data) };
    },
  };
  vm.runInNewContext(scripts.api, ctx);
  await new Promise(r => setImmediate(r));
  return { result: JSON.parse(ctx.window.__result).res, calls, headers: lastHeaders };
}

// ---------- DOM 签到 ----------
function dom(els, { mutate } = {}) {
  let clicks = 0;
  const timers = [];
  const elements = els.map(item => ({
    innerText: item.text,
    disabled: !!item.disabled,
    offsetParent: item.hidden ? null : {},
    getAttribute: () => null,
    click() { clicks++; if (mutate) this.innerText = mutate; },
  }));
  const ctx = {
    window: {},
    document: { querySelectorAll: () => elements },
    setTimeout: (fn, ms) => { timers.push({ fn, ms }); return timers.length; },
  };
  vm.runInNewContext(scripts.dom, ctx);
  if (timers.length) assert.equal(ctx.window.__result, undefined, '点击后应先等站点确认再返回');
  timers.forEach(t => t.fn());
  return { result: JSON.parse(ctx.window.__result).res, clicks };
}

// ---------- DOM 探测（不点击）----------
function probe(els) {
  const elements = els.map(item => ({
    innerText: item.text,
    disabled: !!item.disabled,
    offsetParent: item.hidden ? null : {},
    getAttribute: () => null,
    click() { throw new Error('探测阶段不应点击'); },
  }));
  const ctx = { window: {}, document: { querySelectorAll: () => elements } };
  vm.runInNewContext(scripts.probe, ctx);
  return JSON.parse(ctx.window.__result).probe;
}

// ---------- 余额 ----------
async function balance(bodyText, response) {
  const ctx = {
    window: {},
    document: { body: { innerText: bodyText }, querySelectorAll: () => [] },
    getComputedStyle: () => ({ display: 'block' }),
    localStorage: makeStorage(),
    fetch: async () => ({ ok: response != null, json: async () => response }),
    JSON, Number, String, Math, isFinite, RegExp,
  };
  vm.runInNewContext(scripts.balance, ctx);
  await new Promise(r => setImmediate(r));
  return JSON.parse(ctx.window.__result);
}

// ---------- 通用小工具 ----------
const tick = () => new Promise(r => setImmediate(r));
const tick3 = async () => { await tick(); await tick(); await tick(); };

function store(obj = {}) {
  return { getItem: k => (k in obj ? obj[k] : null) };
}

// ---------- 网络录制钩子环境 ----------
function netEnv({ failFetch = false, storage = {} } = {}) {
  class FakeXHR {
    constructor() { this.listeners = {}; this.status = 0; this.responseText = ''; }
    open() {}
    send() {}
    setRequestHeader() {}
    addEventListener(ev, fn) { (this.listeners[ev] = this.listeners[ev] || []).push(fn); }
    fire(ev) { (this.listeners[ev] || []).forEach(fn => fn()); }
  }
  const ctx = {
    window: {},
    location: { href: 'https://x.com/dashboard', host: 'x.com' },
    URL, Date,
    localStorage: store(storage),
    XMLHttpRequest: FakeXHR,
  };
  ctx.window.fetch = async () => {
    if (failFetch) throw new Error('offline');
    return {
      ok: true, status: 200,
      clone() { return { text: async () => '{"success":true}' }; },
    };
  };
  // 让 window.fetch 与全局 fetch 指向同一个（钩子只包装 window.fetch）
  ctx.fetch = ctx.window.fetch;
  vm.runInNewContext(scripts.netHook, ctx);
  // 钩子包装的是 window.fetch；测试里通过 ctx.window.fetch 调用
  ctx.XMLHttpRequest = FakeXHR;
  return ctx;
}

// ---------- 学习结果打分 ----------
const E = (m, u, s, r, h = {}) => ({ k: 'fetch', m, u, s, r, h });

function learn(entries, storage = {}) {
  const keys = Object.keys(storage);
  const ctx = {
    window: { __sqNet: entries },
    location: { host: 'x.com' },
    URL,
    localStorage: {
      getItem: k => (k in storage ? storage[k] : null),
      key: i => (i < keys.length ? keys[i] : null),
      get length() { return keys.length; },
    },
  };
  vm.runInNewContext(scripts.learn, ctx);
  return JSON.parse(ctx.window.__result);
}

// ---------- 按学习结果回放 ----------
async function callEx(spec, { origin = 'https://x.com', pageUrl, storage = {}, body = {}, ok = true, status = 200 } = {}) {
  const calls = [];
  const ctx = {
    window: {}, location: { origin }, URL, AbortController,
    setTimeout: () => 1, clearTimeout() {},
    localStorage: store(storage),
    fetch: async (p, o) => {
      calls.push({ p, o });
      return { ok, status, text: async () => JSON.stringify(body) };
    },
  };
  vm.runInNewContext(apiExScript(spec, pageUrl || origin), ctx);
  await tick3();
  return { result: JSON.parse(ctx.window.__result).res, calls };
}

(async () => {
  console.log('\n== A. 原有 21 项基线（不得回归）==');
  await okAsync('API success:true → API成功', async () => {
    assert.match((await api({ success: true })).result, /^API成功/);
  });
  await okAsync('API success:false → 失败', async () => {
    assert.match((await api({ success: false, code: 0, message: '失败' })).result, /^失败/);
  });
  await okAsync('API 无明确字段 → 待确认', async () => {
    assert.match((await api({ message: '未签到成功' })).result, /待确认/);
  });
  await okAsync('API 今日已签到 → 已签到', async () => {
    assert.equal((await api({ success: false, message: '今日已签到' })).result, '已签到');
  });
  await okAsync('HTTP 401 → 失败 HTTP 401', async () => {
    assert.match((await api({}, { httpOk: false })).result, /HTTP 401/);
  });
  // 1.8.0 真机验证抓到的缺陷：星驰当天重复签到返回 HTTP 409 "already checked in today"，
  // 早期版本当成失败，卡片显示红色"失败：HTTP 409 already checked in today"。
  await okAsync('apiPost: HTTP 409 already checked in today → 已签到', async () => {
    const r = await api({ message: 'already checked in today' }, { httpOk: false, status: 409 });
    assert.equal(r.result, '已签到');
    assert.doesNotMatch(r.result, /失败/);
  });
  await okAsync('apiPost: HTTP 409 无文案 → 已签到', async () => {
    const r = await api({ message: 'conflict' }, { httpOk: false, status: 409 });
    assert.equal(r.result, '已签到');
  });
  await okAsync('apiPost: HTTP 500 仍判失败（409 修正不误吞真错误）', async () => {
    const r = await api({ message: 'boom' }, { httpOk: false, status: 500 });
    assert.match(r.result, /失败/);
  });
  await okAsync('apiPost: HTTP 403 仍判失败（供调用方回退 DOM）', async () => {
    const r = await api({ message: 'forbidden' }, { httpOk: false, status: 403 });
    assert.match(r.result, /HTTP 403/);
  });
  await okAsync('跨域页面 → 不发起请求', async () => {
    assert.equal((await api({}, { origin: 'https://other.example' })).calls, 0);
  });
  await okAsync('网络异常 → 失败', async () => {
    assert.match((await api({}, { error: true })).result, /^失败/);
  });
  ok('DOM 已有"今日已签到" → 已签到且不点击', () => {
    assert.deepEqual(dom([{ text: '今日已签到' }]), { result: '已签到', clicks: 0 });
  });
  ok('DOM 文案 "Already checked in today" → 已签到且不点击', () => {
    assert.deepEqual(dom([{ text: 'Already checked in today' }]), { result: '已签到', clicks: 0 });
  });
  ok('DOM 文案 "Already claimed" → 已签到且不点击', () => {
    assert.deepEqual(dom([{ text: 'Already claimed' }]), { result: '已签到', clicks: 0 });
  });
  ok('DOM 按钮 disabled → 按钮不可用', () => {
    assert.deepEqual(dom([{ text: '签到', disabled: true }]), { result: '按钮不可用，待确认', clicks: 0 });
  });
  ok('DOM 点击后变"今日已签到" → 已签到，点击 1 次', () => {
    assert.deepEqual(dom([{ text: '签到' }], { mutate: '今日已签到' }), { result: '已签到', clicks: 1 });
  });
  ok('DOM 点击后无变化 → 已点击，点击 1 次', () => {
    assert.deepEqual(dom([{ text: '签到' }]), { result: '已点击', clicks: 1 });
  });
  ok('DOM "删除签到记录" 不误点', () => {
    assert.deepEqual(dom([{ text: '删除签到记录' }]), { result: '未找到签到功能', clicks: 0 });
  });
  ok('DOM 隐藏按钮 → 未找到签到功能', () => {
    assert.deepEqual(dom([{ text: '签到', hidden: true }]), { result: '未找到签到功能', clicks: 0 });
  });
  await okAsync('余额 quota 换算', async () => {
    assert.equal((await balance('', { data: { quota: 946065000 } })).bal, '$1892.13');
  });
  await okAsync('余额 quota 优先于 balance', async () => {
    assert.equal((await balance('', { data: { quota: 1000000000, balance: 5 } })).bal, '$2000.00');
  });
  await okAsync('余额 balance 小数', async () => {
    assert.equal((await balance('', { balance: 25.034 })).bal, '25.03');
  });
  await okAsync('余额极小值 4 位小数', async () => {
    assert.equal((await balance('', { data: { remaining_balance: 0.0012 } })).bal, '0.0012');
  });
  await okAsync('余额页面文本 ¥0.00', async () => {
    assert.equal((await balance('账户余额\n¥0.00', null)).bal, '¥0.00');
  });
  await okAsync('余额页面文本 $2,487.14', async () => {
    assert.equal((await balance('再消耗\n495.01\n得 1 次\n机会\n余额\n$2,487.14\n可用\n5.00', null)).bal, '$2487.14');
  });
  await okAsync('余额 Balance: $12.50', async () => {
    assert.equal((await balance('Balance: $12.50', null)).bal, '$12.50');
  });
  await okAsync('余额负值 $-0.01', async () => {
    assert.equal((await balance('账户余额\n$-0.01', null)).bal, '$-0.01');
  });
  await okAsync('余额无匹配 → null', async () => {
    assert.equal((await balance('no balance here', null)).bal, null);
  });

  console.log('\n== B. 星驰真实文案（New-API Vue 前端 i18n）==');
  // 中文 claimButton: "签到领 {amount}"；英文: "Check in for {amount}"
  ok('"签到领 $0.50" → 点击', () => {
    assert.deepEqual(dom([{ text: '签到领 $0.50' }]), { result: '已点击', clicks: 1 });
  });
  ok('"Check in for $0.50" → 点击', () => {
    assert.deepEqual(dom([{ text: 'Check in for $0.50' }]), { result: '已点击', clicks: 1 });
  });
  ok('"签到领 $0.50" 点完变"今日已签到" → 已签到', () => {
    assert.deepEqual(dom([{ text: '签到领 $0.50' }], { mutate: '今日已签到' }), { result: '已签到', clicks: 1 });
  });
  ok('"今日已签到" → 已签到，不点击', () => {
    assert.deepEqual(dom([{ text: '今日已签到' }]), { result: '已签到', clicks: 0 });
  });
  ok('"Claimed today" → 已签到，不点击', () => {
    assert.deepEqual(dom([{ text: 'Claimed today' }]), { result: '已签到', clicks: 0 });
  });
  ok('disabled 的"签到领 $0.50" → 按钮不可用', () => {
    assert.deepEqual(dom([{ text: '签到领 $0.50', disabled: true }]), { result: '按钮不可用，待确认', clicks: 0 });
  });
  ok('"每日签到"（卡片标题当按钮）→ 点击', () => {
    assert.deepEqual(dom([{ text: '每日签到' }]), { result: '已点击', clicks: 1 });
  });
  ok('"签到领 $0.50" 与"查看签到记录"并存 → 只点前者', () => {
    assert.deepEqual(dom([{ text: '查看签到记录' }, { text: '签到领 $0.50' }]), { result: '已点击', clicks: 1 });
  });
  ok('"已签到，明天再来" → 已签到，不重复点击', () => {
    assert.deepEqual(dom([{ text: '已签到，明天再来' }]), { result: '已签到', clicks: 0 });
  });

  console.log('\n== C. 星驰 Bearer 鉴权（/api/v1/user/checkin）==');
  await okAsync('localStorage.auth_token → 带 Authorization: Bearer', async () => {
    const r = await api({ code: 0, message: '签到成功' }, { token: 'eyJhbGciOi.test.token' });
    assert.equal(r.headers['Authorization'], 'Bearer eyJhbGciOi.test.token');
    assert.match(r.result, /^API成功/);
  });
  await okAsync('localStorage 无 token → 不发 Authorization', async () => {
    const r = await api({ success: true });
    assert.equal(r.headers['Authorization'], undefined);
  });
  await okAsync('token 已含 Bearer 前缀 → 不重复拼接', async () => {
    const r = await api({ success: true }, { token: 'Bearer abc123' });
    assert.equal(r.headers['Authorization'], 'Bearer abc123');
  });
  await okAsync('401 Authorization header is required → 报失败并带原因', async () => {
    const r = await api({ code: 'UNAUTHORIZED', message: 'Authorization header is required' }, { httpOk: false });
    assert.match(r.result, /^失败：HTTP 401/);
    assert.match(r.result, /Authorization header is required/);
  });
  await okAsync('CHECKIN_ALREADY_CLAIMED → 已签到', async () => {
    const r = await api({ message: 'already claimed' });
    assert.equal(r.result, '已签到');
  });

  console.log('\n== D. 页面探测（轮询等待 SPA 渲染）==');
  ok('"今日已签到" → signed', () => assert.equal(probe([{ text: '今日已签到' }]), 'signed'));
  ok('"签到领 300" → ready', () => assert.equal(probe([{ text: '签到领 300' }]), 'ready'));
  ok('"Check in for 300" → ready', () => assert.equal(probe([{ text: 'Check in for 300' }]), 'ready'));
  ok('只有"查看签到记录" → none', () => assert.equal(probe([{ text: '查看签到记录' }]), 'none'));
  ok('空页面 → none（等待重试）', () => assert.equal(probe([]), 'none'));
  ok('隐藏的签到按钮 → none', () => assert.equal(probe([{ text: '签到', hidden: true }]), 'none'));
  ok('"删除签到记录" + "签到领 300" → ready', () =>
    assert.equal(probe([{ text: '删除签到记录' }, { text: '签到领 300' }]), 'ready'));
  ok('已签态优先于可签态', () =>
    assert.equal(probe([{ text: '签到领 300' }, { text: '今日已签到' }]), 'signed'));

  console.log('\n== E. 余额多接口探测链 ==');
  await okAsync('第一接口 /api/user/self 命中 → 用 API 值', async () => {
    assert.equal((await balance('账户余额\n$1.00', { data: { quota: 946065000 } })).bal, '$1892.13');
  });
  await okAsync('接口全 404 → 回退页面文本', async () => {
    assert.equal((await balance('账户余额\n$2,787.07', null)).bal, '$2787.07');
  });
  await okAsync('页面无余额文本且接口全失败 → null', async () => {
    assert.equal((await balance('no balance here', null)).bal, null);
  });

  console.log('\n== F. 网络录制钩子（学习模式基础）==');
  await okAsync('注入后置位 __sqHook，并建立空缓冲', async () => {
    const ctx = netEnv();
    assert.equal(ctx.window.__sqHook, 1);
    assert.deepEqual(Array.from(ctx.window.__sqNet), []);
  });
  await okAsync('重复注入不会重复包装 fetch', async () => {
    const ctx = netEnv();
    const wrapped = ctx.window.fetch;
    vm.runInNewContext(scripts.netHook, ctx);
    assert.equal(ctx.window.fetch, wrapped, '第二次注入应直接 return');
  });
  await okAsync('fetch 被记录：方法/地址/头/体/状态/响应', async () => {
    const ctx = netEnv();
    await ctx.window.fetch('/api/user/checkin', {
      method: 'POST', headers: { 'X-Test': 'v1' }, body: '{"a":1}',
    });
    await tick();
    const e = ctx.window.__sqNet[0];
    assert.equal(e.m, 'POST');
    assert.equal(e.u, 'https://x.com/api/user/checkin', '相对地址应补全为绝对地址');
    assert.equal(e.h['X-Test'], 'v1');
    assert.equal(e.b, '{"a":1}');
    assert.equal(e.s, 200);
    assert.equal(e.r, '{"success":true}', '响应体应被回读');
  });
  await okAsync('fetch 失败也留痕（便于判断接口是否被打过）', async () => {
    const ctx = netEnv({ failFetch: true });
    await ctx.window.fetch('/api/x').catch(() => {});
    await tick();
    assert.equal(ctx.window.__sqNet.length, 1);
    assert.match(ctx.window.__sqNet[0].err, /offline/);
  });
  ok('XHR 被记录：方法/地址/头/体/状态', () => {
    const ctx = netEnv();
    const x = new ctx.XMLHttpRequest();
    x.open('POST', '/api/user/checkin');
    x.setRequestHeader('Authorization', 'Bearer tk');
    x.send('{"b":2}');
    x.status = 200;
    x.responseText = '{"code":0}';
    x.fire('loadend');
    const e = ctx.window.__sqNet[0];
    assert.equal(e.k, 'xhr');
    assert.equal(e.m, 'POST');
    assert.equal(e.u, 'https://x.com/api/user/checkin');
    assert.equal(e.h['Authorization'], 'Bearer tk');
    assert.equal(e.s, 200);
    assert.equal(e.r, '{"code":0}');
  });
  ok('超长响应体被截断（不撑爆内存）', () => {
    const ctx = netEnv();
    const x = new ctx.XMLHttpRequest();
    x.open('GET', '/api/big');
    x.send();
    x.responseText = 'z'.repeat(5000);
    x.fire('loadend');
    assert.equal(ctx.window.__sqNet[0].r.length, 900);
  });

  console.log('\n== G. 接口学习（从录制结果挑接口）==');
  ok('经典 one-api：识别 POST /api/user/checkin + GET /api/user/self', () => {
    const r = learn([
      E('GET', 'https://x.com/api/user/self', 200, '{"success":true,"data":{"quota":100}}'),
      E('POST', 'https://x.com/api/user/checkin', 200, '{"success":true,"message":"签到成功"}'),
      E('GET', 'https://x.com/api/status', 200, '{}'),
    ]);
    assert.equal(r.ok, true);
    assert.equal(r.checkin.m, 'POST');
    assert.equal(r.checkin.p, '/api/user/checkin');
    assert.equal(r.balance.p, '/api/user/self');
  });
  ok('"查看签到记录"不会被误判成签到接口', () => {
    const r = learn([
      E('POST', 'https://x.com/api/user/checkin', 200, '{"success":true,"message":"签到成功"}'),
      E('GET', 'https://x.com/api/user/checkin/history', 200, '{}'),
    ]);
    assert.equal(r.checkin.p, '/api/user/checkin');
  });
  ok('sub2api：Bearer 头反查到 localStorage.auth_token', () => {
    const r = learn([
      E('POST', 'https://x.com/api/v1/user/checkin', 200, '{"code":0,"message":"签到成功"}',
        { Authorization: 'Bearer eyJabc123', 'Content-Type': 'application/json' }),
    ], { auth_token: 'eyJabc123' });
    assert.equal(r.checkin.p, '/api/v1/user/checkin');
    const auth = r.checkin.hdr.find(h => h.n === 'Authorization');
    assert.equal(auth.k, 'bearer');
    assert.equal(auth.s, 'auth_token', '应记下 token 来自哪个键，而不是写死 token');
    assert.ok(!r.checkin.hdr.some(h => h.n === 'Content-Type'), '噪音头应被剔除');
  });
  ok('New-Api-User 头被识别成"用户ID"类型', () => {
    const r = learn([
      E('POST', 'https://x.com/api/user/checkin', 200, '{"success":true,"message":"签到"}',
        { 'New-Api-User': '42' }),
    ]);
    const h = r.checkin.hdr.find(x => x.n === 'New-Api-User');
    assert.equal(h.k, 'uid');
  });
  ok('只有登录请求 → ok:false，不给假接口', () => {
    const r = learn([E('POST', 'https://x.com/api/user/login', 200, '{}')]);
    assert.equal(r.ok, false);
    assert.equal(r.checkin, null);
    assert.equal(r.balance, null);
  });
  ok('跨域请求被排除（不把 CDN/统计接口当签到）', () => {
    const r = learn([
      E('POST', 'https://other.com/api/user/checkin', 200, '{"success":true}'),
      E('GET', 'https://x.com/api/user/self', 200, '{"data":{"quota":1}}'),
    ]);
    assert.equal(r.checkin, null, '跨域签到接口不应入选');
    assert.equal(r.balance.p, '/api/user/self');
  });
  ok('余额接口识别：/api/v1/user/profile 带 balance 字段', () => {
    const r = learn([E('GET', 'https://x.com/api/v1/user/profile', 200, '{"data":{"balance":27.8}}')]);
    assert.equal(r.balance.p, '/api/v1/user/profile');
  });
  ok('401 的签到请求仍被识别（路径对但没带对鉴权）', () => {
    const r = learn([E('POST', 'https://x.com/api/v1/user/checkin', 401, '{"code":"UNAUTHORIZED"}')]);
    assert.equal(r.checkin.p, '/api/v1/user/checkin');
    assert.ok(r.checkin.score < 20, '401 应扣分，提醒用户可能没登录');
  });

  // ---- 1.8.0 真机验证发现：星驰页面加载时先发 GET 查签到状态，点击才发 POST ----
  ok('同路径 GET(查状态) 与 POST(执行签到) 并存 → 选 POST', () => {
    const r = learn([
      E('GET', 'https://x.com/api/v1/user/checkin?timezone=Asia%2FShanghai', 200,
        '{"code":0,"data":{"checked":true}}'),
      E('POST', 'https://x.com/api/v1/user/checkin?timezone=Asia%2FShanghai', 409,
        '{"code":"ALREADY_CHECKED","message":"already checked in today"}'),
    ]);
    assert.equal(r.checkin.m, 'POST', '执行签到必须是写方法');
    assert.equal(r.checkin.p, '/api/v1/user/checkin', '路径应剥掉查询串');
    assert.equal(r.checkin.q, 'timezone=Asia%2FShanghai', '查询串单独存到 q');
  });
  ok('只有 GET 查状态时也能记录（但标明是 GET）', () => {
    const r = learn([
      E('GET', 'https://x.com/api/v1/user/checkin?timezone=Asia%2FShanghai', 200, '{"code":0}'),
    ]);
    assert.equal(r.checkin.m, 'GET');
    assert.equal(r.checkin.q, 'timezone=Asia%2FShanghai');
  });
  ok('查询串不与路径重复拼接', () => {
    const r = learn([
      E('POST', 'https://x.com/api/v1/user/checkin?a=1', 200, '{"success":true}'),
    ]);
    assert.equal(r.checkin.p.indexOf('?'), -1, '路径里不该带 ?');
    assert.equal(r.checkin.q, 'a=1');
  });
  ok('无查询串时 q 为空串', () => {
    const r = learn([E('POST', 'https://x.com/api/user/checkin', 200, '{"success":true}')]);
    assert.equal(r.checkin.q, '');
  });

  console.log('\n== H. 按学习结果回放（apiCallEx）==');
  await okAsync('按 spec 发 POST 并带上 Bearer', async () => {
    const r = await callEx(
      { m: 'POST', p: '/api/v1/user/checkin', hdr: [{ n: 'Authorization', k: 'bearer', s: 'auth_token' }] },
      { storage: { auth_token: 'tk1' }, body: { code: 0, message: '签到成功' } });
    assert.equal(r.calls.length, 1);
    assert.equal(r.calls[0].p, '/api/v1/user/checkin');
    assert.equal(r.calls[0].o.method, 'POST');
    assert.equal(r.calls[0].o.headers['Authorization'], 'Bearer tk1');
    assert.match(r.result, /^API成功/);
  });
  await okAsync('spec 带 q 时回放拼回查询串', async () => {
    const r = await callEx(
      { m: 'POST', p: '/api/v1/user/checkin', q: 'timezone=Asia%2FShanghai', hdr: [] },
      { body: { code: 0 } });
    assert.equal(r.calls[0].p, '/api/v1/user/checkin?timezone=Asia%2FShanghai');
  });
  await okAsync('路径已自带 ? 时不重复拼接 q', async () => {
    const r = await callEx(
      { m: 'POST', p: '/api/v1/user/checkin?x=1', q: 'timezone=UTC', hdr: [] },
      { body: { code: 0 } });
    assert.equal(r.calls[0].p, '/api/v1/user/checkin?x=1');
  });
  await okAsync('spec 无 q 时请求地址不含 ?', async () => {
    const r = await callEx({ m: 'POST', p: '/api/user/checkin', hdr: [] }, { body: { code: 0 } });
    assert.equal(r.calls[0].p, '/api/user/checkin');
  });

  // ---- 学到的是 GET（只查状态）时的二段式回放 ----
  // 真机实测：星驰页面加载发 GET /api/v1/user/checkin，
  // 页面「今日已签到」按钮已禁用，不会再发 POST，所以只能学到 GET。
  await okAsync('GET 签到接口：显示已签到 → 直接判已签到，不再 POST', async () => {
    const r = await callEx({ m: 'GET', p: '/api/v1/user/checkin', hdr: [] },
      { body: { code: 0, data: { checked: true, message: '今日已签到' } } });
    assert.equal(r.calls.length, 1, '只应发一次 GET');
    assert.equal(r.calls[0].o.method, 'GET');
    assert.equal(r.result, '已签到');
  });
  await okAsync('GET 签到接口：显示未签到 → 转 POST 执行', async () => {
    const calls = [];
    const ctx = {
      window: {}, location: { origin: 'https://x.com' }, URL, AbortController,
      setTimeout: () => 1, clearTimeout() {},
      localStorage: store({}),
      fetch: async (p, o) => {
        calls.push({ p, o });
        if (o.method === 'GET') return { ok: true, status: 200, text: async () => '{"code":0,"data":{"checked":false}}' };
        return { ok: true, status: 200, text: async () => '{"code":0,"message":"签到成功"}' };
      },
    };
    vm.runInNewContext(apiExScript({ m: 'GET', p: '/api/v1/user/checkin', hdr: [] }, 'https://x.com'), ctx);
    await tick3();
    assert.equal(calls.length, 2, '应先 GET 再 POST');
    assert.equal(calls[0].o.method, 'GET');
    assert.equal(calls[1].o.method, 'POST');
    assert.equal(calls[1].p, '/api/v1/user/checkin');
    assert.match(JSON.parse(ctx.window.__result).res, /API成功/);
  });
  await okAsync('GET 签到接口：POST 返回 409 → 判已签到', async () => {
    const calls = [];
    const ctx = {
      window: {}, location: { origin: 'https://x.com' }, URL, AbortController,
      setTimeout: () => 1, clearTimeout() {},
      localStorage: store({}),
      fetch: async (p, o) => {
        calls.push({ p, o });
        if (o.method === 'GET') return { ok: true, status: 200, text: async () => '{"code":0}' };
        return { ok: false, status: 409, text: async () => '{"code":"ALREADY_CHECKED","message":"already checked in today"}' };
      },
    };
    vm.runInNewContext(apiExScript({ m: 'GET', p: '/api/v1/user/checkin', hdr: [] }, 'https://x.com'), ctx);
    await tick3();
    assert.equal(JSON.parse(ctx.window.__result).res, '已签到');
  });
  await okAsync('GET 签到接口：GET 网络异常 → 仍尝试 POST', async () => {
    const calls = [];
    const ctx = {
      window: {}, location: { origin: 'https://x.com' }, URL, AbortController,
      setTimeout: () => 1, clearTimeout() {},
      localStorage: store({}),
      fetch: async (p, o) => {
        calls.push({ p, o });
        if (o.method === 'GET') throw new Error('net');
        return { ok: true, status: 200, text: async () => '{"code":0}' };
      },
    };
    vm.runInNewContext(apiExScript({ m: 'GET', p: '/api/v1/user/checkin', hdr: [] }, 'https://x.com'), ctx);
    await tick3();
    assert.equal(calls.length, 2, 'GET 失败也应回退 POST');
    assert.equal(calls[1].o.method, 'POST');
  });
  await okAsync('spec 没给头 → 退回自动探测（uid + token）', async () => {
    const r = await callEx(
      { m: 'POST', p: '/api/user/checkin', hdr: [] },
      { storage: { user: '{"id":7}', token: 'tk2' }, body: { success: true } });
    assert.equal(r.calls[0].o.headers['New-Api-User'], '7');
    assert.equal(r.calls[0].o.headers['Authorization'], 'Bearer tk2');
  });
  await okAsync('spec 的 store 型头从 localStorage 取值', async () => {
    const r = await callEx(
      { m: 'POST', p: '/api/x', hdr: [{ n: 'X-Api-Key', k: 'store', s: 'api_key' }] },
      { storage: { api_key: 'sk-9' }, body: { success: true } });
    assert.equal(r.calls[0].o.headers['X-Api-Key'], 'sk-9');
  });
  await okAsync('GET 型 spec 不带 body', async () => {
    const r = await callEx({ m: 'GET', p: '/api/x', hdr: [] }, { body: { success: true } });
    assert.equal(r.calls[0].o.method, 'GET');
    assert.equal(r.calls[0].o.body, undefined);
  });
  await okAsync('spec 有 body 时带上', async () => {
    const r = await callEx({ m: 'POST', p: '/api/x', hdr: [], b: '{"k":1}' }, { body: { success: true } });
    assert.equal(r.calls[0].o.body, '{"k":1}');
  });
  await okAsync('HTTP 404 → 失败，供调用方回退 DOM', async () => {
    const r = await callEx({ m: 'POST', p: '/api/x', hdr: [] }, { ok: false, status: 404 });
    assert.match(r.result, /HTTP 404/);
  });
  await okAsync('响应含"今日已签到" → 已签到', async () => {
    const r = await callEx({ m: 'POST', p: '/api/x', hdr: [] }, { body: { message: '今日已签到' } });
    assert.equal(r.result, '已签到');
  });
  await okAsync('spec 无路径 → 明确报错，不乱打接口', async () => {
    const r = await callEx({ m: 'POST', p: '', hdr: [] }, {});
    assert.equal(r.calls.length, 0);
    assert.match(r.result, /未配置接口/);
  });

  // ---- 409 / 已签到措辞：1.8.0 真机验证抓到的缺陷 ----
  // 星驰 POST /api/v1/user/checkin 当天重复调用返回
  //   HTTP 409  {"message":"already checked in today"}
  // 早期版本只匹配 "already claimed"，把 409 当失败，卡片显示红色"失败：HTTP 409"。
  await okAsync('HTTP 409 + "already checked in today" → 已签到（非失败）', async () => {
    const r = await callEx({ m: 'POST', p: '/api/x', hdr: [] },
      { ok: false, status: 409, body: { message: 'already checked in today' } });
    assert.equal(r.result, '已签到');
    assert.doesNotMatch(r.result, /失败/, '重复签到不是失败');
  });
  await okAsync('HTTP 409 无论文案如何 → 已签到', async () => {
    const r = await callEx({ m: 'POST', p: '/api/x', hdr: [] },
      { ok: false, status: 409, body: { message: 'conflict' } });
    assert.equal(r.result, '已签到');
  });
  await okAsync('"already claimed" → 已签到', async () => {
    const r = await callEx({ m: 'POST', p: '/api/x', hdr: [] },
      { body: { message: 'Already claimed' } });
    assert.equal(r.result, '已签到');
  });
  await okAsync('"already signed" → 已签到', async () => {
    const r = await callEx({ m: 'POST', p: '/api/x', hdr: [] },
      { body: { message: 'You have already signed today' } });
    assert.equal(r.result, '已签到');
  });
  await okAsync('"checked in today" → 已签到', async () => {
    const r = await callEx({ m: 'POST', p: '/api/x', hdr: [] },
      { body: { message: 'checked in today' } });
    assert.equal(r.result, '已签到');
  });
  await okAsync('"已领取" → 已签到', async () => {
    const r = await callEx({ m: 'POST', p: '/api/x', hdr: [] },
      { body: { message: '今日已领取' } });
    assert.equal(r.result, '已签到');
  });
  await okAsync('非 409 的真实错误仍判失败（不误吞）', async () => {
    const r = await callEx({ m: 'POST', p: '/api/x', hdr: [] },
      { ok: false, status: 500, body: { message: 'internal error' } });
    assert.match(r.result, /失败/);
  });
  await okAsync('HTTP 409 但带明确业务错误码 → 判失败（不误吞）', async () => {
    const r = await callEx({ m: 'POST', p: '/api/x', hdr: [] },
      { ok: false, status: 409, body: { code: 'PARAM_CONFLICT', message: '参数冲突' } });
    assert.match(r.result, /失败/);
  });
  await okAsync('HTTP 409 且 code=0 → 已签到', async () => {
    const r = await callEx({ m: 'POST', p: '/api/x', hdr: [] },
      { ok: false, status: 409, body: { code: 0, message: 'conflict' } });
    assert.equal(r.result, '已签到');
  });
  await okAsync('HTTP 400 且文案含"已签到" → 已签到（文案优先）', async () => {
    const r = await callEx({ m: 'POST', p: '/api/x', hdr: [] },
      { ok: false, status: 400, body: { message: '今日已签到，请明天再来' } });
    assert.equal(r.result, '已签到');
  });
  await okAsync('跨域页面 → 不发起请求', async () => {
    const r = await callEx({ m: 'POST', p: '/api/x', hdr: [] }, { pageUrl: 'https://other.com' });
    assert.equal(r.calls.length, 0);
    assert.match(r.result, /页面已跳转/);
  });

  console.log('\n== I. 余额探测链支持"学习到的接口"==');
  await okAsync('学到的余额接口排在探测链最前面', async () => {
    const hit = [];
    const ctx = {
      window: {},
      document: { body: { innerText: '' }, querySelectorAll: () => [] },
      getComputedStyle: () => ({ display: 'block' }),
      localStorage: makeStorage(),
      fetch: async (p) => {
        hit.push(p);
        return p === '/api/v1/user/profile'
          ? { ok: true, json: async () => ({ data: { balance: 88.5 } }) }
          : { ok: false, json: async () => null };
      },
      JSON, Number, String, Math, isFinite, RegExp,
    };
    const js = raw.readBalance.js
      .replace(/__VAR__/g, 'window.__result')
      .replace(/__ARG0__/g, JSON.stringify('/api/v1/user/profile'))
      .replace(/__ARG1__/g, JSON.stringify(''));
    vm.runInNewContext(js, ctx);
    await tick();
    assert.equal(hit[0], '/api/v1/user/profile', '学到的接口必须第一个试');
    assert.equal(JSON.parse(ctx.window.__result).bal, '88.50');
  });
  await okAsync('学到的余额接口带查询串时也拼上', async () => {
    const hit = [];
    const ctx = {
      window: {},
      document: { body: { innerText: '' }, querySelectorAll: () => [] },
      getComputedStyle: () => ({ display: 'block' }),
      localStorage: makeStorage(),
      fetch: async (p) => {
        hit.push(p);
        return p.startsWith('/api/v1/auth/me')
          ? { ok: true, json: async () => ({ data: { balance: 12.5 } }) }
          : { ok: false, json: async () => null };
      },
      JSON, Number, String, Math, isFinite, RegExp,
    };
    const js = raw.readBalance.js
      .replace(/__VAR__/g, 'window.__result')
      .replace(/__ARG0__/g, JSON.stringify('/api/v1/auth/me'))
      .replace(/__ARG1__/g, JSON.stringify('timezone=Asia%2FShanghai'));
    vm.runInNewContext(js, ctx);
    await tick();
    assert.equal(hit[0], '/api/v1/auth/me?timezone=Asia%2FShanghai');
    assert.equal(JSON.parse(ctx.window.__result).bal, '12.50');
  });
  await okAsync('学习路径为空时不产生空请求', async () => {
    const hit = [];
    const ctx = {
      window: {},
      document: { body: { innerText: '账户余额\n$1.00' }, querySelectorAll: () => [] },
      getComputedStyle: () => ({ display: 'block' }),
      localStorage: makeStorage(),
      fetch: async (p) => { hit.push(p); return { ok: false, json: async () => null }; },
      JSON, Number, String, Math, isFinite, RegExp,
    };
    vm.runInNewContext(scripts.balance, ctx);
    await tick();
    assert.ok(hit.every(p => p), '不应发起空地址请求');
    assert.equal(JSON.parse(ctx.window.__result).bal, '$1.00');
  });

  // ---------- J. 引擎默认端点与调用链接通（源码级静态校验） ----------
  console.log('\n== J. 引擎默认端点与调用链接通 ==');
  const CFG = fs.readFileSync(srcPath('ConfigStore.java'), 'utf8');
  const MAIN = fs.readFileSync(srcPath('MainActivity.java'), 'utf8');

  ok('oneapi 默认签到 /api/user/checkin', () => {
    assert.match(CFG, /"oneapi"\.equals\(engine\)\s*\|\|\s*"newapi"\.equals\(engine\)\)\s*return\s*"\/api\/user\/checkin"/);
  });
  ok('newapi 与 oneapi 同端点', () => {
    const body = CFG.match(/engineDefaultCheckinApi\(String engine\)\s*\{([\s\S]*?)\n    \}/)[1];
    assert.match(body, /"oneapi"\.equals\(engine\)\s*\|\|\s*"newapi"\.equals\(engine\)/, '两个家族共用一条分支');
    assert.match(body, /return "\/api\/user\/checkin"/);
  });
  ok('sub2api 默认签到 /api/v1/user/checkin', () => {
    assert.match(CFG, /"sub2api"\.equals\(engine\)\)\s*return\s*"\/api\/v1\/user\/checkin"/);
  });
  ok('custom 不给默认签到端点（避免乱打接口）', () => {
    const body = CFG.match(/engineDefaultCheckinApi\(String engine\)\s*\{([\s\S]*?)\n    \}/)[1];
    assert.ok(!/custom/.test(body), 'custom 不应出现在默认端点分支');
    assert.match(body, /return "";\s*$/, '其余一律返回空串，交给 DOM/学习');
  });
  ok('余额默认端点按家族区分', () => {
    assert.match(CFG, /engineDefaultBalanceApi[\s\S]{0,400}\/api\/user\/self[\s\S]{0,200}\/api\/v1\/user\/profile/);
  });
  ok('checkinPath 回退顺序：学习 > 手填 > 引擎默认', () => {
    const body = CFG.match(/String checkinPath\(\)\s*\{([\s\S]*?)\n        \}/)[1];
    const iSpec = body.indexOf('specPath(checkinSpec)');
    const iApi = body.indexOf('checkinApi');
    const iEng = body.indexOf('engineDefaultCheckinApi');
    assert.ok(iSpec >= 0 && iApi > iSpec && iEng > iApi, `顺序应为 spec<${iSpec}> api<${iApi}> engine<${iEng}>`);
  });
  ok('单站签到走 checkinPath 而非裸 checkinApi', () => {
    assert.match(MAIN, /putExtra\("checkinApi",\s*s\.checkinPath\(\)\)/);
    assert.ok(!/putExtra\("checkinApi",\s*s\.checkinApi/.test(MAIN), '不应再直接传 checkinApi');
  });
  ok('批量签到也走 checkinPath', () => {
    const body = MAIN.match(/private void runBatchJs[\s\S]*?\n    \}/)[0];
    assert.ok(body.includes('s.checkinPath()'), '批量应解析引擎默认');
  });
  ok('隐藏 WebView 不再是 1dp 视口', () => {
    assert.ok(!/hiddenWeb,\s*new[^;]*dp\(1\),\s*dp\(1\)/.test(MAIN), '1dp×1dp 会压塌响应式布局');
    assert.match(MAIN, /dp\(360\),\s*dp\(640\)/, '应为 360×640 真实视口');
  });
  ok('余额失败不写签到状态位', () => {
    const body = MAIN.match(/private void handleWebResult[\s\S]*?\n    \}/)[0];
    assert.ok(body.includes('balErrText'), '应有独立余额错误字段');
    assert.ok(!/setMeta\([^)]*"st"[^)]*余额/.test(body), '不应把余额写进 st');
  });

  console.log('\n' + '='.repeat(64));
  console.log(`通过 ${pass} 项，失败 ${fails.length} 项`);
  if (fails.length) {
    console.log('\n失败明细：');
    fails.forEach(f => console.log(' - ' + f.name + ' :: ' + f.msg));
    process.exitCode = 1;
  }
})();
