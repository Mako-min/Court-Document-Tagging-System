<script setup>
import { ref, onMounted } from 'vue';
import { useRouter } from 'vue-router';
import { api, tell, time } from './api';
const router = useRouter(),
  guides = ref([]),
  docs = ref([]),
  people = ref([]),
  title = ref(''),
  guide = ref(''),
  selected = ref({}),
  trial = ref(false),
  busy = ref(false);
onMounted(async () => {
  guides.value = (await api('/guides')).filter((g) => g.status === 'PUBLISHED');
  guide.value = guides.value[0]?.version_id;
  docs.value = (await api('/documents')).filter((d) => d.source_id);
  people.value = await api('/users');
});
async function create() {
  busy.value = true;
  try {
    const documents = Object.values(selected.value);
    if (trial.value) {
      if (documents.length !== 1) throw Error('每次试标请选择一份文书');
      await api('/trials', {
        guide_version_id: guide.value,
        text_id: documents[0].text_id,
        members: documents[0].annotators,
      });
    } else await api('/tasks', { title: title.value, guide_version_id: guide.value, documents });
    tell('分配成功');
    router.push(trial.value ? '/trial' : '/tasks');
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <div class="page-heading">
    <div>
      <h1>创建任务</h1>
      <p>逐篇分配至少两位标注员。每篇文书仅选择一个确认稿。</p>
    </div>
  </div>
  <div class="stack">
    <div class="box stack">
      <div class="row">
        <label class="check">
          <input type="radio" :value="false" v-model="trial" />
          正式标注
        </label>
        <label class="check">
          <input type="radio" :value="true" v-model="trial" />
          独立试标
        </label>
      </div>
      <label v-if="!trial">
        任务名称
        <input v-model="title" placeholder="如：买卖合同纠纷标注 · 第一组" />
      </label>
      <label>
        绑定指南
        <select v-model="guide">
          <option v-for="g in guides" :value="g.version_id" :key="g.version_id">
            {{ g.title }} · 版本 {{ g.revision }}
          </option>
        </select>
      </label>
    </div>
    <section class="box stack">
      <h2>已确认的文书</h2>
      <div v-for="d in docs" :key="d.text_id" class="line stack">
        <label class="check">
          <input
            type="checkbox"
            :checked="!!selected[d.text_id]"
            @change="
              $event.target.checked
                ? (selected[d.text_id] = { text_id: d.text_id, annotators: [], reviewer: '' })
                : delete selected[d.text_id]
            "
          />
          {{ d.title }} · {{ d.case_no }}　{{ time(d.created_at) }}
        </label>
        <div class="hint">{{ d.text_id }}</div>
        <div v-if="selected[d.text_id]" class="row strip">
          <strong>标注员</strong>
          <label
            class="check"
            v-for="p of people.filter((p) => p.role === 'ANNOTATOR')"
            :key="p.user_id"
          >
            <input type="checkbox" v-model="selected[d.text_id].annotators" :value="p.user_id" />
            {{ p.display_name }}
          </label>
          <select v-if="!trial" v-model="selected[d.text_id].reviewer">
            <option value="">指定裁定者</option>
            <option
              v-for="p of people.filter((p) => p.role === 'REVIEWER')"
              :key="p.user_id"
              :value="p.user_id"
            >
              {{ p.display_name }}
            </option>
          </select>
        </div>
      </div>
      <button class="button primary" @click="create" :disabled="busy">确认并分配</button>
    </section>
  </div>
</template>
