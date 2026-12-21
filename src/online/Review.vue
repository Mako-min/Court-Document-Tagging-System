<script setup>
import { computed, nextTick, ref, onMounted } from 'vue';
import { useRoute } from 'vue-router';
import { api, stages, tell, uid, pretty, time } from './api';
import Diagram from './Diagram.vue';
import Segmentation from './Segmentation.vue';
import { segments } from '../utils/segmentation';
const { task, doc } = useRoute().params;
const path = '/tasks/' + task + '/documents/' + doc;
const ws = ref(),
  batch = ref(),
  choices = ref([]),
  cuts = ref([]),
  cutReason = ref(''),
  attempted = ref(false),
  experts = ref([]),
  expert = ref(''),
  note = ref(''),
  graph = ref(),
  confirmed = ref(false),
  busy = ref(false),
  request = ref(),
  selected = ref(0);
const d = computed(() => ws.value?.document),
  report = computed(() => batch.value?.report);
async function load() {
  ws.value = await api(path + '/review');
  experts.value = await api('/users');
  graph.value = null;
  confirmed.value = false;
}
onMounted(load);
async function compare() {
  batch.value = await api(path + '/comparisons', {});
  selected.value = 0;
  attempted.value = false;
  request.value = null;
  cuts.value = report.value.inputs[0].snapshot.boundaries || [];
  choices.value = (report.value.differences || []).map((g) => ({
    index: g.same ? 0 : '',
    reason: g.same ? '经核对，候选一致' : '',
    custom: pretty(g.candidates[0].result),
  }));
  await load();
}
function missing(choice) {
  if (choice.index === '') return '待选择';
  if (!choice.reason.trim()) return '待填理由';
  return '';
}
async function decide() {
  if (busy.value) return;
  busy.value = true;
  try {
    const r = report.value;
    attempted.value = true;
    if (r.stage === 'CUT' && !cutReason.value.trim()) {
      document.getElementById('cut-reason').focus();
      return;
    }
    const first = choices.value.findIndex(missing);
    if (first !== -1) {
      selected.value = first;
      await nextTick();
      const selector = choices.value[first].index === '' ? 'input[type=radio]' : 'input[type=text]';
      document.querySelector(`#decision-${first} ${selector}`).focus();
      return;
    }
    const decisions = (r.differences || []).map((g, i) => {
      const x = choices.value[i];
      const o = g.candidates[x.index];
      return {
        difference_id: g.difference_id,
        candidates: g.candidates.map((o) => o.source),
        action: o ? 'ADOPT' : x.index,
        selected: o?.source || null,
        reason: x.reason.trim(),
        result: o ? o.result : x.index === 'MODIFY' ? JSON.parse(x.custom) : null,
      };
    });
    const cmd = {
      stage: r.stage,
      comparison_id: batch.value.comparison_id,
      expected_revision: batch.value.revision,
      source_submission_ids: r.source_submission_ids,
      guide_version_id: d.value.guide_version_id,
      text_version_id: d.value.text_id,
      segmentation_version_id: d.value.cut_id,
      element_map: r.element_map,
      decisions,
      boundaries: cuts.value,
      reason: r.stage === 'CUT' ? cutReason.value.trim() : undefined,
    };
    const content = JSON.stringify(cmd);
    if (request.value?.content !== content) request.value = { id: uid(), content };
    if (!confirm('确认全部处理意见并推进阶段？')) return;
    await api(path + (r.stage === 'RELATION' ? '/relation-decisions' : '/decisions'), {
      ...cmd,
      request_id: request.value.id,
    });
    batch.value = null;
    cutReason.value = '';
    await load();
    tell('已完成本阶段裁定');
  } finally {
    busy.value = false;
  }
}
async function finish(back) {
  await api(path + '/finalize', {
    expected_revision: d.value.revision,
    graph_version_id: graph.value?.graph_version_id,
    confirmed: confirmed.value,
    return: back,
  });
  await load();
  tell(back ? '已退回关系裁定' : '已定稿，成果已锁定');
}
async function addNote() {
  await api(path + '/notes', { content: note.value, expert_id: expert.value || null });
  note.value = '';
  await load();
}
async function reply(n) {
  const content = prompt('填写补充材料或专家结论落实说明');
  if (!content) return;
  await api('/notes/' + n.note_id + '/replies', {
    content,
    action: n.status === 'ANSWER' ? 'CLOSED' : 'OPEN',
  });
  await load();
}
</script>
<template>
  <div class="stack" v-if="ws">
    <div class="row spread">
      <div>
        <RouterLink to="/tasks" class="plain">← 任务管理</RouterLink>
        <h1>{{ d.task_title }} · {{ stages[d.stage] }}</h1>
        <p class="hint">{{ d.guide_version_id }} · {{ d.text_id }}</p>
      </div>
      <button class="button" @click="load">刷新进度</button>
    </div>
    <section class="box stack">
      <h2>裁判理由</h2>
      <p class="copy">{{ d.body }}</p>
      <template v-if="!['FINAL', 'GRAPH'].includes(d.stage)">
        <div class="row spread">
          <span>
            已交 {{ ws.submitted.length }} / {{ ws.assigned.length }}　未交
            {{ ws.assigned.filter((x) => !ws.submitted.includes(x)).join('、') || '无' }}
          </span>
          <button class="button primary" @click="compare" :disabled="ws.submitted.length < 2">
            比对最新提交
          </button>
        </div>
      </template>
      <RouterLink class="button primary" v-if="d.stage === 'FINAL'" to="/tasks">
        返回任务查看定稿
      </RouterLink>
    </section>
    <template v-if="report">
      <div class="split">
        <div class="box stack" v-for="r in report.inputs" :key="r.submission_id">
          <h2>{{ r.submitted_by }} 的正式提交</h2>
          <p class="hint">{{ r.submission_id }}</p>
          <Diagram v-if="r.snapshot.relations" :data="r.snapshot" :guide="d.guide_version_id" />
          <div v-for="e in r.snapshot.elements" :key="e.id" class="item">
            {{ e.id }} · {{ e.type }} {{ e.subtype }} [{{ e.start }}, {{ e.end }})　{{ e.text }}
          </div>
          <div v-if="r.snapshot.boundaries" class="stack">
            <p
              v-for="(p, i) in segments(d.body, r.snapshot.boundaries)"
              :key="p.start"
              class="item"
              :class="{
                warn:
                  i < r.snapshot.boundaries.length &&
                  report.inputs.some((row) => !row.snapshot.boundaries.includes(p.end)),
              }"
            >
              第 {{ i + 1 }} 段　{{ p.text }}
            </p>
          </div>
        </div>
      </div>
      <template v-if="report.stage === 'CUT'">
        <section class="box stack">
          <strong>最低切割一致性 {{ (report.minimum * 100).toFixed(2) }}% · 须严格超过 80%</strong>
          <p v-for="p in report.pairs" :key="p.a + p.b">
            {{ p.a }} / {{ p.b }}　交集 {{ p.common }} · 并集 {{ p.union }} ·
            {{ (p.score * 100).toFixed(2) }}%
          </p>
          <p class="hint">
            橙色表示该段末尾的分段位置有分歧。{{
              report.minimum <= 0.8
                ? '请通过质量反馈通知标注员修正后重新提交。'
                : '请核对下方统一分段。'
            }}
          </p>
        </section>
        <Segmentation
          v-if="report.minimum > 0.8"
          :key="batch.comparison_id"
          v-model="cuts"
          :body="d.body"
          :locked="busy"
          review
        />
        <section v-if="report.minimum > 0.8" class="box stack">
          <label>
            核对理由（必填）
            <input id="cut-reason" v-model="cutReason" required />
            <span v-if="attempted && !cutReason.trim()" role="alert" class="tag warn">
              请填写统一切割的核对理由
            </span>
          </label>
        </section>
      </template>
      <section v-else class="box stack">
        <h2>逐项核对 · {{ report.differences.filter((g) => !g.same).length }} 处差异</h2>
        <p class="hint">
          每个编号都有独立的裁定理由。请逐项选择处理方式并填写理由，再确认本阶段结果。
        </p>
        <div class="row">
          <button
            v-for="(g, i) in report.differences"
            :key="g.difference_id"
            class="button small"
            :class="{ primary: selected === i }"
            @click="selected = i"
          >
            {{ g.difference_id }} ·
            {{ missing(choices[i]) || (g.same && choices[i].index === 0 ? '一致' : '已完成') }}
          </button>
        </div>
        <details v-if="report.stage === 'RELATION'">
          <summary>定稿要素编号与原文范围</summary>
          <p v-for="e in report.elements" :key="e.id">
            {{ e.id }} · {{ e.type }} [{{ e.start }}, {{ e.end }}) {{ e.text }}
          </p>
        </details>
        <div
          v-for="(g, i) in report.differences"
          :key="g.difference_id"
          v-show="selected === i"
          :id="'decision-' + i"
          class="stack"
        >
          <span v-if="attempted && choices[i].index === ''" role="alert" class="tag warn">
            请为 {{ g.difference_id }} 选择处理方式
          </span>
          <label v-for="(c, j) in g.candidates" :key="j" class="item">
            <span class="row">
              <input type="radio" v-model="choices[i].index" :value="j" />
              采纳 {{ c.source.join(' / ') }}
            </span>
            <strong>
              {{ c.result.type }} ·
              {{ c.result.text || c.result.objects.map((o) => o.object_id).join(' → ') }}
            </strong>
          </label>
          <div class="row">
            <label class="check">
              <input type="radio" v-model="choices[i].index" value="MODIFY" />
              修改结果
            </label>
            <label class="check">
              <input type="radio" v-model="choices[i].index" value="OMIT" />
              排除该项
            </label>
          </div>
          <textarea
            class="code"
            v-if="choices[i].index === 'MODIFY'"
            rows="9"
            v-model="choices[i].custom"
          />
          <label>
            {{ g.difference_id }} · 协商意见与裁定理由（必填）
            <input type="text" v-model="choices[i].reason" required />
            <span
              v-if="attempted && choices[i].index !== '' && !choices[i].reason.trim()"
              role="alert"
              class="tag warn"
            >
              请填写 {{ g.difference_id }} 的裁定理由
            </span>
          </label>
        </div>
      </section>
      <button class="button primary" :disabled="busy || report.minimum <= 0.8" @click="decide">
        确认本阶段结果
      </button>
    </template>
    <section v-if="d.stage === 'GRAPH'" class="box stack">
      <h2>复核裁定版图示</h2>
      <button
        class="button"
        @click="
          api(path + '/review-graph', {}).then((g) => {
            graph = g;
            confirmed = false;
          })
        "
      >
        按裁定版生成图示
      </button>
      <template v-if="graph">
        <Diagram :data="ws.result" :guide="d.guide_version_id" />
        <pre class="copy">{{ graph.graph.roles }}</pre>
        <label class="check">
          <input type="checkbox" v-model="confirmed" />
          已核对对象范围、方向、角色和嵌套
        </label>
        <button class="button primary" @click="finish(false)" :disabled="!confirmed">
          确认并锁定成果
        </button>
      </template>
      <button class="button" @click="finish(true)">退回修正关系</button>
    </section>
    <section v-if="ws.comparisons.length" class="box stack">
      <h2>质量反馈与专家裁决</h2>
      <div class="row" v-if="d.stage !== 'FINAL'">
        <input v-model="note" placeholder="公开反馈请勿包含个人答案，专家转办可附原始意见" />
        <select v-model="expert">
          <option value="">向本篇成员发布反馈</option>
          <option v-for="p in experts" :key="p.user_id" :value="p.user_id">
            {{ p.display_name }}
          </option>
        </select>
        <button class="button" @click="addNote">记录或转办</button>
      </div>
      <div class="item" v-for="n in ws.notes" :key="n.note_id">
        {{ n.content }} · {{ n.status }}
        <p v-for="r in n.replies" :key="r.reply_id">{{ r.author }}　{{ r.content }}</p>
        <button
          class="button small"
          v-if="['SUPPLEMENT', 'ANSWER'].includes(n.status)"
          @click="reply(n)"
        >
          {{ n.status === 'ANSWER' ? '确认落实' : '补充材料' }}
        </button>
      </div>
      <details>
        <summary>查看历次比对与裁定依据</summary>
        <details
          v-for="item in [...ws.decisions, ...ws.comparisons]"
          :key="item.decision_id || item.cmp_id"
        >
          <summary>
            {{ time(item.decided_at || item.created_at) }} · {{ item.decision_id || item.cmp_id }}
          </summary>
          <pre class="copy">{{ pretty(item) }}</pre>
        </details>
      </details>
    </section>
  </div>
</template>
