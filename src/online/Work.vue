<script setup>
import { computed, ref, onMounted, onBeforeUnmount } from 'vue';
import { onBeforeRouteLeave, onBeforeRouteUpdate, useRoute } from 'vue-router';
import { api, stages, tell, fail, uid, time, problem, pretty } from './api';
import Editor from './Editor.vue';
import Segmentation from './Segmentation.vue';
import { segments } from '../utils/segmentation';
import Compare from './Compare.vue';
const { task, doc, set } = useRoute().params;
const base = '/tasks/' + task + '/documents/' + doc + '/annotation-sets/' + set;
const ws = ref(),
  data = ref(),
  draft = ref(),
  pending = ref(),
  receipt = ref(),
  dirty = ref(false),
  saving = ref(false),
  busy = ref(false),
  checked = ref(false),
  conflict = ref(),
  failed = ref(false),
  final = ref(),
  generation = ref(0);
const d = computed(() => ws.value?.document),
  stage = computed(() => d.value?.stage);
const editable = computed(() => ['CUT', 'ELEMENT', 'RELATION'].includes(stage.value));
const history = computed(() => ws.value?.history || []);
const bindings = computed(() => ({
  stage: stage.value,
  text_version_id: d.value.text_id,
  guide_version_id: d.value.guide_version_id,
  segmentation_version_id: d.value.cut_id,
  reviewed_element_version_id: d.value.reviewed_id,
  offset_unit: 'unicode_code_point',
}));
let queue, timer;
async function load() {
  const state = await api(base);
  draft.value = state.draft || { revision: 0 };
  data.value =
    state.snapshot ||
    {
      CUT: { boundaries: [] },
      ELEMENT: { elements: [] },
      RELATION: { elements: state.reviewed?.elements || [], relations: [] },
    }[state.document.stage];
  ws.value = state;
  dirty.value = false;
  failed.value = false;
  conflict.value = null;
  checked.value = false;
  generation.value++;
  receipt.value = history.value.find(
    (h) => h.stage === stage.value && h.source_revision === draft.value.revision,
  );
  if (stage.value === 'FINAL') {
    const row = (await api('/tasks')).find((t) => t.set_id === set);
    if (row?.final_id) final.value = await api('/results/' + row.final_id);
  }
}
onMounted(load);
function change(value) {
  data.value = value;
  dirty.value = true;
  checked.value = false;
  receipt.value = null;
  clearTimeout(timer);
  if (!conflict.value) timer = setTimeout(() => save().catch(fail), 900);
}
async function persist() {
  saving.value = true;
  try {
    do {
      const current = data.value;
      const saved = await api(
        base + '/draft',
        { ...bindings.value, ...current, expected_revision: draft.value.revision },
        'PUT',
      );
      draft.value = saved;
      dirty.value = current !== data.value;
      failed.value = false;
      problem.value = '';
    } while (dirty.value);
  } catch (e) {
    failed.value = true;
    if (e.code === 'STALE_REVISION') conflict.value = await api(base);
    throw e;
  } finally {
    saving.value = false;
    queue = null;
  }
}
function save() {
  clearTimeout(timer);
  if (conflict.value) throw Error('请先核对两个版本');
  if (queue) return queue;
  if (!dirty.value && draft.value.revision) return Promise.resolve();
  queue = persist();
  return queue;
}
async function generate() {
  busy.value = true;
  try {
    await save();
    const g = await api(base + '/graphs', {
      relation_version_id: draft.value.version_id,
      expected_revision: draft.value.revision,
    });
    draft.value.graph_id = g.graph_version_id;
    checked.value = false;
    tell('图示已保存，请核对箭头、关系和对象');
  } finally {
    busy.value = false;
  }
}
async function send(query = false) {
  if (busy.value) return;
  busy.value = true;
  try {
    if (!pending.value) {
      await save();
      if (stage.value === 'RELATION' && (!draft.value.graph_id || !checked.value))
        throw Error('请先生成并核对当前版本的图示');
      if (
        !confirm(
          (stage.value === 'CUT'
            ? '当前已分为 ' +
              (data.value.boundaries.length + 1) +
              ' 段。提交后，裁定者会比对大家的分段。\n'
            : '') +
            '确认提交' +
            stages[stage.value] +
            '？\n' +
            d.value.task_title +
            ' · ' +
            doc +
            '\n正文 ' +
            d.value.text_id +
            '\n指南 ' +
            d.value.guide_version_id +
            '\n修订 ' +
            draft.value.revision +
            ' · ' +
            draft.value.version_id +
            '\n' +
            (draft.value.graph_id || ''),
        )
      )
        return;
      pending.value = JSON.parse(
        JSON.stringify({
          ...bindings.value,
          ...data.value,
          request_id: uid(),
          expected_revision: draft.value.revision,
          ...(stage.value === 'RELATION'
            ? {
                relation_version_id: draft.value.version_id,
                graph_version_id: draft.value.graph_id,
              }
            : {}),
        }),
      );
    }
    const result = query
      ? await api(base + '/submissions/by-request/' + pending.value.request_id)
      : await api(base + '/submissions', pending.value);
    receipt.value = result;
    pending.value = null;
    ws.value.history.unshift({ ...result, snapshot: data.value });
    tell('已提交，回执已保存');
  } catch (e) {
    if (e.status && e.status < 500 && e.status !== 404 && !query) pending.value = null;
    throw e;
  } finally {
    busy.value = false;
  }
}
function leave() {
  return (
    !(dirty.value || busy.value || pending.value) || confirm('还有未保存或未确认的操作，确定离开？')
  );
}
onBeforeRouteLeave(leave);
onBeforeRouteUpdate(leave);
function unload(e) {
  if (dirty.value || pending.value || busy.value) {
    e.preventDefault();
    e.returnValue = true;
  }
}
window.addEventListener('beforeunload', unload);
onBeforeUnmount(() => {
  clearTimeout(timer);
  window.removeEventListener('beforeunload', unload);
});
</script>
<template>
  <div v-if="ws" class="stack">
    <div class="row spread">
      <div>
        <RouterLink class="plain" to="/tasks">← 任务管理</RouterLink>
        <h1>{{ d.task_title }} · {{ stages[stage] }}</h1>
        <details v-if="stage === 'CUT'" class="hint break">
          <summary>查看文书与指南版本</summary>
          文书 {{ doc }}　正文 {{ d.text_id }}　指南 {{ d.guide_version_id }}
        </details>
        <p v-else class="hint break">
          {{ doc }}　指南 {{ d.guide_version_id }}　正文 {{ d.text_id }}　{{ d.cut_id || '' }}
        </p>
      </div>
      <button class="button" :disabled="busy || dirty || pending || saving" @click="load">
        刷新阶段
      </button>
    </div>
    <div v-if="pending" class="strip row warn">
      提交结果未确认 · {{ pending.request_id }}
      <button class="button" :disabled="busy" @click="send(true)">查询提交状态</button>
      <button class="button" :disabled="busy" @click="send()">原请求重试</button>
    </div>
    <div v-if="receipt" class="strip good">
      已提交 · {{ receipt.submission_id }}　{{
        time(receipt.submitted_at)
      }}　等待其他成员与裁定者确认。
    </div>
    <div v-if="conflict" class="box stack">
      <h2>版本冲突 · 以下为服务端草稿，请与当前输入核对</h2>
      <div v-if="stage === 'CUT' && conflict.snapshot?.boundaries" class="stack">
        <p
          v-for="(p, i) in segments(d.body, conflict.snapshot.boundaries)"
          :key="p.start"
          class="item"
        >
          第 {{ i + 1 }} 段　{{ p.text }}
        </p>
      </div>
      <pre v-else class="copy">{{ pretty(conflict.snapshot) }}</pre>
      <div class="row">
        <button class="button" @click="load">放弃本页改动并重新载入</button>
        <button
          class="button"
          v-if="conflict.document.stage === stage"
          @click="
            draft = conflict.draft;
            conflict = null;
            save();
          "
        >
          已核对，按本页内容另存新版
        </button>
      </div>
    </div>
    <template v-if="editable">
      <section class="box row spread">
        <span class="hint">
          修订 {{ draft.revision }} ·
          {{
            saving
              ? '保存中…'
              : failed
                ? '保存失败'
                : dirty
                  ? '有未保存改动'
                  : draft.saved_at
                    ? '已保存 ' + time(draft.saved_at)
                    : '尚未保存'
          }}
        </span>
        <div class="row" v-if="!pending">
          <button class="button" :disabled="busy || saving || !!conflict" @click="save">
            保存草稿
          </button>
          <template v-if="stage === 'RELATION'">
            <button class="button" :disabled="busy || !!receipt" @click="generate">
              生成并保存图示
            </button>
            <label v-if="draft.graph_id && !dirty" class="check">
              <input type="checkbox" v-model="checked" />
              已核对图示
            </label>
          </template>
          <button
            class="button primary"
            :disabled="
              busy || saving || !!receipt || !!conflict || (stage === 'RELATION' && !checked)
            "
            @click="send()"
          >
            {{ stage === 'CUT' ? '提交个人切割' : '提交阶段结果' }}
          </button>
        </div>
      </section>
      <div class="hint" v-if="stage === 'RELATION'">
        {{
          dirty || !draft.graph_id
            ? '关系更改后，请重新生成图示。'
            : '已绑定图示 ' + draft.graph_id
        }}　修改关系时可移除旧连线，再建立新连线。
      </div>
      <Segmentation
        v-if="stage === 'CUT'"
        :key="generation"
        :body="d.body"
        :model-value="data.boundaries"
        :locked="busy || !!pending"
        @update:model-value="change({ boundaries: $event })"
      />
      <Editor
        v-else
        :key="generation"
        :stage="stage"
        :body="d.body"
        :guide="d.guide_version_id"
        :defs="d.definitions"
        :cut="ws.cut?.boundaries"
        :locked="busy || !!pending"
        :model-value="data"
        @update:model-value="change"
      />
    </template>
    <div v-else-if="stage === 'GRAPH'" class="box">关系已裁定，等待最终图示复核。</div>
    <template v-if="final">
      <p>浅橙色标出与定稿不同的要素或关系。</p>
      <details class="box">
        <summary>分段与原始要素对照</summary>
        <div class="split">
          <div
            v-for="(cuts, i) in [
              history.find((h) => h.stage === 'CUT')?.snapshot.boundaries,
              ws.cut?.boundaries,
            ]"
            :key="i"
            class="stack"
          >
            <h3>{{ i ? '统一切割' : '个人切割' }}</h3>
            <p v-if="!cuts">该阶段缺少可对照的结果</p>
            <div class="stack" v-else>
              <span
                v-for="(part, j) in segments(d.body, cuts)"
                :key="part.start"
                class="item"
                :class="{
                  warn:
                    j < cuts.length &&
                    !(
                      i
                        ? history.find((h) => h.stage === 'CUT')?.snapshot.boundaries
                        : ws.cut?.boundaries
                    )?.includes(part.end),
                }"
              >
                第 {{ j + 1 }} 段　{{ part.text }}
              </span>
            </div>
          </div>
        </div>
        <Compare
          v-if="history.find((h) => h.stage === 'ELEMENT')"
          :left="history.find((h) => h.stage === 'ELEMENT').snapshot"
          :right="{ elements: final.elements }"
          :guide="d.guide_version_id"
        />
        <p v-else>该阶段缺少可对照的个人要素。</p>
      </details>
      <Compare
        v-if="history.find((h) => h.stage === 'RELATION')"
        :left="history.find((h) => h.stage === 'RELATION').snapshot"
        :right="final"
        :guide="d.guide_version_id"
      />
    </template>
    <details class="box">
      <summary>个人提交历史 · {{ history.length }}</summary>
      <details v-for="h in history" :key="h.submission_id">
        <summary>{{ stages[h.stage] }}　{{ time(h.submitted_at) }}　{{ h.submission_id }}</summary>
        <pre class="copy">{{ pretty(h) }}</pre>
      </details>
    </details>
  </div>
  <p v-else class="wait">正在读取个人标注集…</p>
</template>
