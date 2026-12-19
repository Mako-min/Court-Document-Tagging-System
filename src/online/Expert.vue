<script setup>
import { onMounted, ref } from 'vue';
import { api, pretty, tell } from './api';
const notes = ref([]);
async function load() {
  notes.value = await api('/expert');
}
onMounted(load);
async function reply(n, action) {
  await api('/notes/' + n.note_id + '/replies', { action, content: n.reply, reason: n.reason });
  await load();
  tell('已返回原裁定者');
}
</script>
<template>
  <div class="stack">
    <h1>专家裁决</h1>
    <div v-if="!notes.length" class="box">暂无分派的事项。</div>
    <section v-for="n in notes" :key="n.note_id" class="box stack">
      <h2>{{ n.content }} · {{ n.status }}</h2>
      <details>
        <summary>查看关联比对与材料</summary>
        <pre class="copy">{{ pretty(n.report) }}</pre>
      </details>
      <p v-for="r in n.replies" :key="r.reply_id">{{ r.author }} · {{ r.content }}</p>
      <template v-if="n.status === 'OPEN'">
        <label>
          裁决结论或补充要求
          <textarea v-model="n.reply" />
        </label>
        <label>
          裁决依据
          <input v-model="n.reason" />
        </label>
        <div class="row">
          <button class="button" @click="reply(n, 'SUPPLEMENT')">要求补充</button>
          <button class="button primary" @click="reply(n, 'ANSWER')">提交裁决</button>
        </div>
      </template>
    </section>
  </div>
</template>
