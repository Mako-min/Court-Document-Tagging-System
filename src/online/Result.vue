<script setup>
import { onMounted, ref } from 'vue';
import { api, pretty } from './api';
import { useRoute } from 'vue-router';
import { downloadFile } from '../utils/annotation';
import Diagram from './Diagram.vue';
const path = '/results/' + useRoute().params.id,
  data = ref(),
  diagram = ref();
onMounted(async () => (data.value = await api(path)));
async function save(format) {
  const value = await api(path + '/export?format=' + format, {});
  const name = [value.source_task_id, value.source_document_id, value.result_version].join('-');
  if (format === 'json') downloadFile(pretty(value), name + '.json', 'application/json');
  else await diagram.value.save(name, format);
}
</script>
<template>
  <div v-if="data" class="stack">
    <div class="row spread">
      <h1>定稿成果</h1>
      <div class="row">
        <button class="button" v-for="f in ['json', 'svg', 'png']" :key="f" @click="save(f)">
          导出 {{ f.toUpperCase() }}
        </button>
      </div>
    </div>
    <div class="hint">{{ data.result_version }}　任务下全部文书定稿后可导出。</div>
    <div class="split">
      <div class="box stack">
        <h2>裁判理由</h2>
        <p class="copy">{{ data.text.content }}</p>
        <div v-for="e of data.elements" :key="e.id" class="item">
          {{ e.id }} · {{ e.type }}　{{ e.text }}
        </div>
        <details>
          <summary>查看结构化成果</summary>
          <pre class="copy">{{ pretty(data) }}</pre>
        </details>
      </div>
      <div class="box"><Diagram ref="diagram" :data="data" :guide="data.guide.version_id" /></div>
    </div>
  </div>
</template>
