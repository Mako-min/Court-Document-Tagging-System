<script setup>
import { computed } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { api, roles, problem, notice, user } from './api';
import Icon from '../components/Icon.vue';
import LoginView from '../views/LoginView.vue';
const route = useRoute(),
  router = useRouter();
function navFor(role) {
  return [
    ['/tasks', '任务管理', 'LayoutGrid', ['ADMIN', 'ANNOTATOR', 'REVIEWER']],
    ['/materials', '文书与指南', 'Files', ['ADMIN']],
    ['/assign', '创建任务', 'Plus', ['ADMIN']],
    ['/trial', '试标校准', 'GitCompareArrows', ['ADMIN', 'ANNOTATOR']],
    ['/learning', '教学练习', 'BookOpen', ['TEACHER', 'STUDENT', 'ADMIN']],
    ['/expert', '专家裁决', 'Scale', ['EXPERT']],
    ['/accounts', '账号与审计', 'Users', ['ADMIN']],
  ].filter((n) => n[3].includes(role));
}
const nav = computed(() => navFor(user.value?.role));
async function login(username, password) {
  const account = await api('/auth/login', { username, password });
  problem.value = '';
  // 复制的页面可能停在其他角色的路径，先切到本人的首页再挂载视图。
  await router.replace(navFor(account.role)[0][0]);
  user.value = account;
}
async function logout() {
  if (await router.push('/profile?exit=1')) return;
  await api('/auth/logout', {});
  user.value = null;
}
</script>
<template>
  <LoginView v-if="!user" :authenticate="login" />
  <div v-else class="app-shell live">
    <header class="topbar">
      <RouterLink class="brand" :to="nav[0][0]">
        <span class="brand-mark">明</span>
        <span>
          <strong>
            明理
            <span class="brand-divider">/</span>
            裁判文书标注
          </strong>
          <small>LEGAL ARGUMENT ANNOTATION</small>
        </span>
      </RouterLink>
      <nav class="main-nav">
        <RouterLink
          v-for="[path, title, icon] of nav"
          :key="path"
          :to="path"
          :class="{
            active:
              route.path === path ||
              (path === '/tasks' && /^\/(work|review|results)/.test(route.path)),
          }"
        >
          <Icon :name="icon" />
          {{ title }}
        </RouterLink>
      </nav>
      <div class="header-actions">
        <RouterLink to="/profile" title="修改密码">
          {{ user.name }} · {{ roles[user.role] }}
        </RouterLink>
        <button class="icon-button" @click="logout" aria-label="退出登录" title="退出登录">
          <Icon name="LogOut" />
        </button>
      </div>
    </header>
    <main class="main-container"><RouterView :key="route.fullPath" /></main>
  </div>
  <div class="toast-stack" aria-live="polite">
    <button v-if="problem" class="toast error" @click="problem = ''">{{ problem }}　×</button>
    <div v-else-if="notice" class="toast">{{ notice }}</div>
  </div>
</template>
