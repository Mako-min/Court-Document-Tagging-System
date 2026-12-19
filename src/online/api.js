import { ref } from 'vue';
export const user = ref(),
  notice = ref(''),
  problem = ref('');
export const roles = {
  ADMIN: '项目负责人',
  ANNOTATOR: '标注员',
  REVIEWER: '裁定者',
  TEACHER: '教师',
  STUDENT: '学生',
  EXPERT: '领域专家',
};
export const stages = {
  CUT: '个人切割',
  ELEMENT: '要素标注',
  RELATION: '关系标注',
  GRAPH: '图示复核',
  FINAL: '已定稿',
};
export const uid = () => crypto.randomUUID();
export const pretty = (o) => JSON.stringify(o, null, 2);
export const time = (s) =>
  s ? new Date(/Z$|[+-]\d\d:\d\d$/.test(s) ? s : s + 'Z').toLocaleString('zh-CN') : '—';
export const docPath = (d) => '/tasks/' + d.task_id + '/documents/' + d.document_id;
let timer;
export function tell(message) {
  problem.value = '';
  notice.value = message;
  clearTimeout(timer);
  timer = setTimeout(() => (notice.value = ''), 3600);
}
export function fail(e) {
  problem.value = e.message || String(e);
}
export async function api(path, body, method = body === undefined ? 'GET' : 'POST') {
  let response;
  const file = body instanceof FormData;
  try {
    response = await fetch('/api' + path, {
      method,
      headers: { 'X-Mingli': '1', ...(file ? {} : { 'Content-Type': 'application/json' }) },
      body: file ? body : JSON.stringify(body),
      signal: AbortSignal.timeout(30000),
    });
  } catch {
    throw Error('连接中断或超时，请保留当前页面并重试。');
  }
  const raw = await response.text();
  let value;
  try {
    value = raw ? JSON.parse(raw) : null;
  } catch {
    throw Error('服务未响应，请检查后端与代理配置。');
  }
  if (!response.ok) {
    if (response.status === 401 && path != '/auth/login') user.value = null;
    throw Object.assign(Error(value?.message || '服务暂不可用，请确认后端已启动。'), {
      code: value?.code,
      status: response.status,
    });
  }
  return value;
}
