<script setup>
import { ref, onMounted, computed } from 'vue';
import { api, tell, pretty } from './api';
const newFile = (text) => new File([text], '手动录入.txt');
const docs = ref([]),
  guides = ref([]),
  tab = ref('doc'),
  query = ref(''),
  uploaded = ref(),
  source = ref(),
  form = ref({ metadata: {} }),
  config = ref(''),
  chosen = ref(),
  busy = ref(false),
  manual = ref('');
const grouped = computed(() =>
  docs.value.filter(
    (d) =>
      !d.source_id && [d.title, d.case_no, d.case_metadata.court].join(' ').includes(query.value),
  ),
);
async function load() {
  [docs.value, guides.value] = await Promise.all([api('/documents'), api('/guides')]);
  config.value = pretty(guides.value.find((g) => g.version_id === 'G03')?.definitions);
}
onMounted(load);
function clear() {
  source.value = null;
  uploaded.value = null;
  chosen.value = null;
  form.value = { metadata: {} };
  manual.value = '';
  config.value = pretty(guides.value.find((g) => g.version_id === 'G03')?.definitions);
}
async function upload(file) {
  if (!file) return;
  if (file.size > 10485760) throw Error('所选文件 ' + file.size + ' 字节，超过 10 MiB');
  busy.value = true;
  try {
    const data = new FormData();
    data.append('file', file);
    let r = await api('/files', data);
    if (r.duplicates) {
      if (
        !confirm(
          '疑似重复文件：' + r.duplicates.map((d) => d.filename).join('、') + '。仍要新建吗？',
        )
      )
        return;
      r = await api('/files?force=true', data);
    }
    uploaded.value = r;
    form.value.title = file.name.replace(/\.[^.]+$/, '');
  } finally {
    busy.value = false;
  }
}
async function create() {
  if (tab.value === 'guide') {
    chosen.value = await api('/guides', {
      file_key: uploaded.value.file_key,
      title: form.value.title,
      definitions: JSON.parse(config.value),
      previous: form.value.previous || null,
    });
    await load();
    config.value = pretty(chosen.value.definitions);
    tell('已保存待发布指南');
    return;
  }
  if (
    docs.value.some((d) => d.case_no === form.value.case_no) &&
    !confirm('已有相同案号，仍要创建？')
  )
    return;
  openSource(await api('/documents', { ...form.value, file_key: uploaded.value.file_key }));
  await load();
}
function openSource(s) {
  source.value = {
    ...s,
    start: s.start ?? 0,
    end: s.end ?? Array.from(s.body).length,
    corrected: s.candidate || s.body,
  };
  uploaded.value = null;
}
async function confirmText() {
  const s = source.value;
  await api('/documents/' + s.document_id + '/confirm', {
    source_id: s.text_id,
    start: s.start,
    end: s.end,
    body: s.corrected,
  });
  clear();
  await load();
  tell('已保存新的裁判理由版本');
}
async function publish() {
  await api('/guides/' + chosen.value.version_id + '/publish', {
    definitions: JSON.parse(config.value),
  });
  clear();
  await load();
  tell('已发布，现有任务的指南绑定保持不变');
}
async function edit(d) {
  const title = prompt('文书标题', d.title);
  if (!title) return;
  const no = prompt('案号', d.case_no);
  if (!no) return;
  const court = prompt('法院', d.case_metadata.court);
  if (!court) return;
  const category = prompt('案由', d.case_metadata.category);
  if (!category) return;
  await api(
    '/documents/' + d.document_id,
    { title, case_no: no, metadata: { court, category } },
    'PUT',
  );
  await load();
}
</script>
<template>
  <div class="page-heading">
    <div>
      <h1>文书与指南</h1>
      <p>原件单独保留。重新校正正文或发布新版指南，不改变历史任务。</p>
    </div>
    <div class="row">
      <button
        v-for="[key, title] of [
          ['doc', '裁判文书'],
          ['guide', '标注指南'],
        ]"
        :key="key"
        class="button"
        :class="{ primary: key === tab }"
        @click="
          tab = key;
          clear();
        "
      >
        {{ title }}
      </button>
    </div>
  </div>
  <div class="split">
    <section class="box stack">
      <template v-if="tab === 'doc'">
        <h2>文书库</h2>
        <input v-model="query" placeholder="搜索案号、法院或标题" />
        <div v-for="d in grouped" :key="d.text_id" class="item stack">
          <div>
            <strong>{{ d.title }}</strong>
            <p class="hint">{{ d.case_no }} · {{ d.case_metadata.court }}</p>
          </div>
          <div class="row">
            <button class="button small" @click="api('/texts/' + d.text_id).then(openSource)">
              查看与校正
            </button>
            <button class="plain" @click="edit(d)">编辑案情</button>
            <button class="plain" @click="api('/files/' + d.file_key)">下载原件</button>
          </div>
          <span class="hint">
            {{ docs.find((x) => x.source_id === d.text_id)?.text_id || '待人工确认' }}
          </span>
        </div>
      </template>
      <template v-else>
        <h2>指南版本</h2>
        <div v-for="g in guides" :key="g.version_id" class="item stack">
          <strong>{{ g.title }} · 修订 {{ g.revision }}</strong>
          <div class="row">
            <span class="tag">{{ g.status === 'PUBLISHED' ? '已发布' : '待配置' }}</span>
            <button
              class="plain"
              @click="
                chosen = g;
                config = pretty(g.definitions);
              "
            >
              {{ g.status === 'PUBLISHED' ? '查看规则' : '继续配置' }}
            </button>
            <button v-if="g.file_key" class="plain" @click="api('/files/' + g.file_key)">
              下载原件
            </button>
          </div>
        </div>
      </template>
    </section>
    <section class="box stack">
      <div class="row spread">
        <h2>{{ source ? '确认裁判理由' : chosen ? '核对指南规则' : '导入材料' }}</h2>
        <button class="plain" @click="clear">重新开始</button>
      </div>
      <template v-if="source">
        <p class="hint">
          {{
            source.candidate ? '已定位候选范围，可继续调整。' : '待人工处理，请指定下方原文范围。'
          }}
        </p>
        <p class="copy strip">{{ source.body }}</p>
        <div class="row">
          <label>
            起点
            <input type="number" min="0" v-model.number="source.start" />
          </label>
          <label>
            终点（不含）
            <input type="number" v-model.number="source.end" />
          </label>
          <button
            class="button"
            @click="
              source.corrected = Array.from(source.body).slice(source.start, source.end).join('')
            "
          >
            按区间取文
          </button>
        </div>
        <label>
          校正稿
          <textarea rows="10" v-model="source.corrected" />
        </label>
        <button class="button primary" @click="confirmText">确认并保存新版本</button>
      </template>
      <template v-else>
        <template v-if="!chosen">
          <label>
            UTF-8 TXT、DOCX 或文字 PDF · 最大 10 MiB
            <input
              type="file"
              accept=".txt,.docx,.pdf"
              :disabled="busy"
              @change="
                upload($event.target.files[0]);
                $event.target.value = '';
              "
            />
          </label>
          <details v-if="!uploaded">
            <summary>直接录入文本</summary>
            <textarea rows="7" v-model="manual" />
            <button class="button" @click="upload(newFile(manual))">使用录入内容</button>
          </details>
          <p v-if="busy">正在提取文字…</p>
          <template v-if="uploaded">
            <p class="copy strip">{{ uploaded.body }}</p>
            <label>
              标题
              <input v-model="form.title" />
            </label>
            <template v-if="tab === 'doc'">
              <label>
                案号
                <input v-model="form.case_no" />
              </label>
              <label>
                法院
                <input v-model="form.metadata.court" />
              </label>
              <label>
                案由
                <input v-model="form.metadata.category" />
              </label>
            </template>
            <label v-else>
              修订自
              <select
                v-model="form.previous"
                @change="
                  config = pretty(
                    guides.find((g) => g.version_id === form.previous)?.definitions ||
                      guides.at(-1).definitions,
                  )
                "
              >
                <option value="">新指南</option>
                <option v-for="g in guides" :key="g.version_id" :value="g.version_id">
                  {{ g.title }} · {{ g.revision }}
                </option>
              </select>
            </label>
          </template>
        </template>
        <template v-if="tab === 'guide' && (uploaded || chosen)">
          <p class="hint">请逐项核对命题、非命题、子类型和五类关系。来源对象在前，终点在后。</p>
          <textarea
            class="code"
            v-model="config"
            rows="20"
            :readonly="chosen?.status === 'PUBLISHED'"
          />
        </template>
        <button v-if="chosen?.status === 'DRAFT'" class="button primary" @click="publish">
          确认发布指南
        </button>
        <button v-else-if="uploaded && !chosen" class="button primary" @click="create">
          {{ tab === 'doc' ? '建立文书，核对裁判理由' : '保存待发布指南' }}
        </button>
      </template>
    </section>
  </div>
</template>
