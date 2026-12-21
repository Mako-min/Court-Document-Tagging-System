// Run only against a disposable database seeded by this project.
import assert from 'node:assert/strict';
const base = process.env.TEST_API;
const password = process.env.SEED_PASSWORD;
assert(
  base && password && process.env.CONFIRM_TEST_DB === 'yes',
  '请为独立测试库设置 TEST_API、SEED_PASSWORD 和 CONFIRM_TEST_DB=yes',
);
// 同一个浏览器里的标签页共享 Cookie，各自保留登录响应中的标识。
let cookie = '';
async function login(username) {
  let key = '';
  async function request(path, body, status = 200, method = body === undefined ? 'GET' : 'POST') {
    const file = body instanceof FormData;
    const res = await fetch(base + path, {
      method,
      headers: {
        cookie,
        'X-Mingli': '1',
        ...(key ? { 'X-Mingli-Tab': key } : {}),
        ...(file ? {} : { 'Content-Type': 'application/json' }),
      },
      body: file ? body : JSON.stringify(body),
    });
    cookie = res.headers.get('set-cookie')?.split(';')[0] || cookie;
    if (path === '/auth/login') key = res.headers.get('X-Mingli-Tab');
    const raw = await res.text();
    if (res.ok && path.startsWith('/files/')) {
      assert.equal(res.status, status);
      return raw;
    }
    const value = raw ? JSON.parse(raw) : null;
    if (status === null) return { status: res.status, value };
    assert.equal(res.status, status, username + ' ' + path + ' ' + raw.slice(0, 400));
    return value;
  }
  await request('/auth/login', { username, password });
  assert(key && cookie);
  const headers = { 'X-Mingli-Tab': key };
  assert.equal((await fetch(base + '/auth/me', { headers })).status, 401);
  return request;
}
const admin = await login('ADMIN');
const [a, b, c, t, s, e] = await Promise.all(['A', 'B', 'C', 'T', 'S', 'E'].map(login));
const secondAdmin = await login('ADMIN');
await secondAdmin('/auth/logout', {});
await secondAdmin('/auth/me', undefined, 401);
assert.equal((await fetch(base + '/auth/me', { headers: { cookie } })).status, 401);
for (const [id, client] of Object.entries({ ADMIN: admin, A: a, B: b, C: c })) {
  assert.equal((await client('/auth/me')).id, id);
}
await c('/tasks', {}, 403);
await c('/files/SAMPLE', undefined, 403);
assert.equal(await admin('/files/SAMPLE'), '被告已签收货物。被告应支付货款。');
const body = '被告已签收货物。被告应支付货款。𠮷';
const file = new FormData();
file.append('file', new Blob([body]), 'case.txt');
const upload = await admin('/files?force=true', file);
const source = await admin('/documents', {
  file_key: upload.file_key,
  title: '回归检查',
  case_no: crypto.randomUUID(),
  metadata: { court: '模拟法院', category: '买卖合同' },
});
const doc = source.document_id;
const text = await admin('/documents/' + doc + '/confirm', {
  source_id: source.text_id,
  start: 0,
  end: 17,
  body,
});
const taskInput = {
  title: '独立测试',
  guide_version_id: 'G03',
  documents: [{ text_id: text.text_id, annotators: ['A', 'A'], reviewer: 'C' }],
};
await admin('/tasks', taskInput, 422);
taskInput.documents[0].annotators.push('B');
const { task_id: task } = await admin('/tasks', taskInput);
const path = '/tasks/' + task + '/documents/' + doc;
const paths = await Promise.all(
  [a, b].map(async (user) => {
    const row = (await user('/tasks')).find((r) => r.task_id === task);
    const own = path + '/annotation-sets/' + row.set_id;
    await user(own, undefined, 409);
    await user('/tasks/' + task + '/ack', {});
    return own;
  }),
);
await b(paths[0], undefined, 403);
await b(paths[0] + '/draft', {}, 403, 'PUT');
await b(paths[0] + '/submissions', {}, 403);
const defs = {
  guide_version_id: 'G03',
  text_version_id: text.text_id,
  offset_unit: 'unicode_code_point',
};
function sample(i) {
  const p = i ? 'Q7' : 'P1',
    q = i ? 'Q8' : 'P2';
  const elements = [
    {
      id: p,
      start: 0,
      end: 7,
      text: '被告已签收货物',
      category: '命题',
      type: '事实判断',
      subtype: null,
    },
    {
      id: q,
      start: 8,
      end: 15,
      text: '被告应支付货款',
      category: '命题',
      type: '结论',
      subtype: null,
    },
    { id: 'N', start: 16, end: 17, text: '𠮷', category: '非命题', type: '其它', subtype: null },
  ];
  const relations = [
    {
      id: i ? 'R7' : 'R1',
      type: i ? '反对' : '支持',
      direction: 'source_to_target',
      objects: [
        { object_type: 'element', object_id: p, role: 'source' },
        { object_type: 'element', object_id: q, role: 'target' },
      ],
    },
  ];
  return { elements, relations };
}
for (const stage of ['CUT', 'ELEMENT', 'RELATION']) {
  for (const [i, user] of [a, b].entries()) {
    const own = paths[i];
    const ws = await user(own);
    const { elements, relations } = sample(i);
    const data = {
      ...defs,
      stage,
      expected_revision: 0,
      ...(stage === 'CUT'
        ? { boundaries: [8] }
        : { segmentation_version_id: ws.document.cut_id, elements }),
      ...(stage === 'RELATION'
        ? { relations, reviewed_element_version_id: ws.document.reviewed_id }
        : {}),
    };
    if (stage === 'CUT')
      await user(own + '/submissions', { ...data, stage: 'RELATION', request_id: 'early' }, 409);
    const draft = await user(own + '/draft', data, 200, 'PUT');
    await user(own + '/draft', data, 409, 'PUT');
    const cmd = { ...data, request_id: crypto.randomUUID(), expected_revision: draft.revision };
    if (stage === 'RELATION') {
      cmd.relation_version_id = draft.version_id;
      const graph = await user(own + '/graphs', cmd);
      cmd.graph_version_id = graph.graph_version_id;
      const wrong = await user(own + '/submissions', { ...cmd, graph_version_id: 'OLD' }, 422);
      assert.equal(wrong.code, 'GRAPH_MISMATCH');
      await user(own + '/submissions', { ...cmd, elements: [] }, 422);
      const broken = structuredClone(data);
      broken.relations[0].objects[0] = {
        role: 'source',
        object_type: 'relation',
        object_id: relations[0].id,
      };
      broken.expected_revision = 1;
      await user(own + '/draft', broken, 422, 'PUT');
    }
    const post = own + '/submissions';
    const lookup = post + '/by-request/' + cmd.request_id;
    await user(lookup, undefined, 404);
    assert.equal((await user(post, { ...cmd, expected_revision: 0 }, 409)).code, 'STALE_REVISION');
    const start = performance.now();
    const both = await Promise.all([user(post, cmd, null), user(post, cmd, null)]);
    assert.deepEqual(both.map((x) => x.status).sort(), [200, 201], JSON.stringify(both));
    assert.deepEqual(both[0].value, both[1].value);
    assert.deepEqual(await user(lookup), both[0].value);
    await [b, a][i](lookup, undefined, 403);
    assert.equal(
      (await user(post, { ...cmd, expected_revision: 2 }, 409)).code,
      'REQUEST_CONFLICT',
    );
    assert.equal(
      (await user(post, { ...cmd, request_id: crypto.randomUUID() }, 409)).code,
      'REVISION_SUBMITTED',
    );
    console.log(
      stage,
      i,
      '并发重发、回读、换号和越权检查通过',
      Math.round(performance.now() - start),
      'ms',
    );
  }
  const cmp = await c(path + '/comparisons', {});
  const { report } = cmp;
  const d = (await c(path + '/review')).document;
  const cmd = {
    ...defs,
    stage,
    request_id: crypto.randomUUID(),
    expected_revision: cmp.revision,
    comparison_id: cmp.comparison_id,
    source_submission_ids: report.source_submission_ids,
    segmentation_version_id: d.cut_id,
    element_map: report.element_map,
    boundaries: [8],
    reason: stage === 'CUT' ? '切割一致' : undefined,
    decisions: report.differences?.map((g) => ({
      difference_id: g.difference_id,
      candidates: g.candidates.map((o) => o.source),
      selected: g.candidates[0].source,
      action: 'ADOPT',
      result: g.candidates[0].result,
      reason: '依据原文',
    })),
  };
  const end = path + (stage === 'RELATION' ? '/relation-decisions' : '/decisions');
  const incomplete = structuredClone(cmd);
  if (stage === 'CUT') {
    delete incomplete.reason;
    assert.match((await c(end, incomplete, 400)).message, /核对理由/);
  } else {
    const item = incomplete.decisions.at(-1);
    item.reason = '　 ';
    const error = await c(end, incomplete, 400);
    assert.equal(error.message, '请填写 ' + item.difference_id + ' 的裁定理由');
  }
  assert.equal((await c(path + '/review')).document.stage, stage);
  if (stage === 'RELATION') {
    const n = await c(path + '/notes', { expert_id: 'E', content: '请核对箭头' });
    await c(end, cmd, 422);
    await e('/notes/' + n.note_id + '/replies', {
      action: 'ANSWER',
      content: '支持',
      reason: '已签收',
    });
    await c('/notes/' + n.note_id + '/replies', { action: 'CLOSED', content: '已核对' });
  }
  const receipt = await c(end, cmd, 201);
  assert.deepEqual(await c(end, cmd), receipt);
}
const graph = await c(path + '/review-graph', {});
const fin = await c(path + '/finalize', {
  expected_revision: 3,
  graph_version_id: graph.graph_version_id,
  confirmed: true,
});
const url = '/results/' + fin.final_id;
await a(url);
await a(url + '/export?format=json', {}, 403);
const exported = await c(url + '/export?format=json', {});
const bad = structuredClone(exported);
bad.relations[0].objects[0].object_id = 'MISSING';
await t('/imports?confirm=true', bad, 422);
await t('/imports', exported);
const imp = await t('/imports?confirm=true', exported);
assert((await t('/imports')).some((row) => row.import_id === imp.import_id));
assert.equal((await fetch(base + '/files/SAMPLE')).status, 401);
const ex = await t('/exercises', { ...imp, title: '对照练习', members: ['S'], confirmed: true });
const exercise = async (user) =>
  (await user('/exercises')).find((r) => r.exercise_id === ex.exercise_id);
assert(!('standard' in (await exercise(s))));
const answer = '/exercises/' + ex.exercise_id + '/answer';
await s(answer, { ...sample(0), expected_revision: 0 }, 200, 'PUT');
assert.equal((await exercise(t)).submitted, 0);
await s(answer, { ...sample(0), expected_revision: 1, submit: true }, 200, 'PUT');
assert((await exercise(s)).standard);
assert.equal((await exercise(t)).submitted, 1);
await s(answer, { ...sample(0), expected_revision: 2 }, 409, 'PUT');
const trial = await admin('/trials', {
  text_id: text.text_id,
  guide_version_id: 'G03',
  members: ['A', 'B'],
});
await a('/trials/' + trial.trial_id, { ...sample(0), ack: true });
await b('/trials/' + trial.trial_id, { ...sample(1), ack: true });
assert(
  (await admin('/trials')).some(
    (r) => r.trial_id === trial.trial_id && r.relations.differences.length === 1,
  ),
);
await admin('/trials/' + trial.trial_id, { comment: '核对支持和反对' });
console.log('授权、三阶段裁定、专家处理、定稿、交换、练习和试标通过', task, fin.final_id);
