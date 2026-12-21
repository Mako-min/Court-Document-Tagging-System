import { createRouter, createWebHashHistory } from 'vue-router';
import App from './Shell.vue';
import { api, user, fail, problem } from './api';
import { restoreTab, tabKey } from './tab';
import './online.css';

export async function start(createApp) {
  const views = import.meta.glob(['./*.vue', '!./Shell.vue']);
  const routes = [
    ['/tasks', '任务管理', 'Tasks'],
    ['/work/:task/:doc/:set', '标注工作台', 'Work'],
    ['/review/:task/:doc', '冲突裁定', 'Review'],
    ['/materials', '文书与指南', 'Materials'],
    ['/assign', '创建任务', 'Assign'],
    ['/accounts', '账号与审计', 'Accounts'],
    ['/learning', '教学练习', 'Learning'],
    ['/trial', '试标校准', 'Learning'],
    ['/expert', '专家裁决', 'Expert'],
    ['/results/:id', '定稿成果', 'Result'],
    ['/profile', '修改密码', 'Accounts'],
  ];
  const router = createRouter({
    history: createWebHashHistory(),
    routes: [
      ...routes.map(([path, title, view]) => ({
        path,
        meta: { title },
        component: views[`./${view}.vue`],
      })),
      { path: '/:rest(.*)*', redirect: '/tasks' },
    ],
    scrollBehavior: () => ({ top: 0 }),
  });
  router.afterEach((to) => {
    document.title = to.meta.title + ' · 明理';
    problem.value = '';
  });
  try {
    await restoreTab();
    if (tabKey) user.value = await api('/auth/me');
  } catch (e) {
    if (e.status !== 401) fail(e);
  }
  const app = createApp(App);
  app.config.errorHandler = fail;
  app.use(router).mount('#app');
}
