<script setup>
import { ref, onMounted } from 'vue';
import { useRoute } from 'vue-router';
import { api, roles, tell, time, user } from './api';
const admin = useRoute().path === '/accounts';
const form = ref({ role: 'ANNOTATOR' }),
  events = ref([]),
  users = ref([]);
async function load() {
  if (admin) {
    users.value = await api('/users');
    events.value = await api('/audit');
  }
}
onMounted(load);
async function save() {
  await api(admin ? '/users' : '/auth/password', form.value);
  form.value = { role: 'ANNOTATOR' };
  if (admin) {
    tell('已创建账号');
    await load();
  } else {
    user.value = null;
    tell('已修改密码，请重新登录');
  }
}
</script>
<template>
  <div class="page-heading">
    <h1>{{ admin ? '账号与审计' : '修改密码' }}</h1>
  </div>
  <div class="split">
    <form class="box stack" @submit.prevent="save">
      <h2>{{ admin ? '新增成员' : '验证身份' }}</h2>
      <label>
        登录名
        <input required v-model="form.username" autocomplete="username" />
      </label>
      <template v-if="admin">
        <label>
          显示名
          <input required v-model="form.name" />
        </label>
        <label>
          角色
          <select v-model="form.role">
            <option v-for="(v, k) in roles" :key="k" :value="k">{{ v }}</option>
          </select>
        </label>
      </template>
      <label v-else>
        当前密码
        <input type="password" required v-model="form.old" autocomplete="current-password" />
      </label>
      <label>
        新密码 · 至少 10 个字符
        <input
          type="password"
          required
          minlength="10"
          v-model="form.password"
          autocomplete="new-password"
        />
      </label>
      <button class="button primary">确认</button>
    </form>
    <section v-if="admin" class="box stack">
      <h2>成员 · {{ users.length }}</h2>
      <div v-for="u in users" :key="u.user_id" class="row spread">
        {{ u.display_name }}
        <span class="tag">{{ roles[u.role] }}</span>
      </div>
      <details>
        <summary>最近 200 条审计记录</summary>
        <p v-for="e in events" :key="e.event_id" class="line">
          {{ time(e.occurred_at) }} · {{ e.actor_id }} · {{ e.action }} · {{ e.object_id }} ·
          {{ e.outcome }}
        </p>
      </details>
    </section>
  </div>
</template>
