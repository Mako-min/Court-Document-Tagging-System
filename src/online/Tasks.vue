<script setup>
import { ref, computed, onMounted } from 'vue';
import { api, user, stages, tell } from './api';
import Icon from '../components/Icon.vue';
const rows = ref([]),
  filter = ref(''),
  stage = ref(''),
  guide = ref(),
  page = ref(1),
  loading = ref(true);
const quality = ref();
async function load() {
  rows.value = await api('/tasks');
  loading.value = false;
}
async function feedback(r) {
  quality.value = { ...(await api('/tasks/' + r.td_id + '/quality')), row: r };
  window.scrollTo(0, 0);
}
onMounted(load);
const visible = computed(() =>
  rows.value.filter(
    (r) =>
      (!stage.value || r.stage === stage.value) &&
      [r.task_title, r.title, r.case_no, r.task_id].join(' ').includes(filter.value.trim()),
  ),
);
async function read(r) {
  guide.value = { ...(await api('/guides/' + r.guide_version_id)), row: r };
  window.scrollTo(0, 0);
}
async function ack() {
  await api('/tasks/' + guide.value.row.task_id + '/ack', {});
  guide.value = null;
  await load();
  tell('已确认本任务指南，可以进入工作台');
}
</script>
<template>
  <div class="page-heading">
    <div>
      <h1>{{ user.role === 'REVIEWER' ? '裁定工作台' : '任务管理' }}</h1>
      <p>按篇查看材料、个人进度与阶段。所有成员交齐后由裁定者确认。</p>
    </div>
    <div class="row">
      <button class="button" @click="load">
        <Icon name="RotateCcw" :size="15" />
        刷新
      </button>
      <RouterLink v-if="user.role === 'ADMIN'" to="/assign" class="button primary">
        ＋ 创建任务
      </RouterLink>
    </div>
  </div>
  <div class="stack">
    <section class="box stack" v-if="quality">
      <div class="row spread">
        <h2>{{ quality.row.title }} · 质量反馈</h2>
        <button class="button" @click="quality = null">收起</button>
      </div>
      <p v-if="!quality.feedback.length">暂无反馈。</p>
      <p v-for="f in quality.feedback" :key="f.created_at">
        {{ f.content }}　{{ f.author }} · {{ f.created_at }} UTC
      </p>
      <div v-for="c in quality.comparisons" :key="c.cmp_id" class="item">
        {{ stages[c.stage] }} · {{ c.participants }} 人 · {{ c.created_at }} UTC　{{
          c.minimum != null
            ? '最低一致性 ' + (100 * c.minimum).toFixed(2) + '%'
            : c.items + ' 个核对项'
        }}
        <p v-for="p in c.pairs" :key="p.a + p.b">
          {{ p.a }} / {{ p.b }}　{{ (100 * p.score).toFixed(2) }}%
        </p>
      </div>
    </section>
    <section v-if="guide" class="box stack">
      <div class="row spread">
        <h2>{{ guide.title }} · {{ guide.version_id }}</h2>
        <button class="button" @click="guide = null">收起</button>
      </div>
      <p class="copy">
        {{
          guide.body ||
          '依次完成个人切割、要素标注和关系标注。每一阶段请先保存并检查，再提交给裁定者。'
        }}
      </p>
      <div v-for="(items, c) in guide.definitions.categories" :key="c">
        {{ c }}　{{ items.join(' · ') }}
      </div>
      <div>关系　{{ Object.keys(guide.definitions.relation_types).join(' · ') }}</div>
      <details>
        <summary>查看子类型和连接规则</summary>
        <pre class="copy">{{ guide.definitions }}</pre>
      </details>
      <button
        v-if="guide.row.set_id && !guide.row.confirmed_at"
        class="button primary"
        @click="ack"
      >
        我已阅读并理解本版指南
      </button>
    </section>
    <div class="stats">
      <div
        class="box"
        v-for="[title, count, icon] in [
          ['任务文书', rows.length, 'Files'],
          ['标注进行中', rows.filter((r) => !r.final_id).length, 'Highlighter'],
          ['已定稿', rows.filter((r) => r.final_id).length, 'CheckCheck'],
        ]"
        :key="title"
      >
        <div>
          <span class="hint">{{ title }}</span>
          <strong>{{ count }}</strong>
        </div>
        <Icon :name="icon" :size="28" />
      </div>
    </div>
    <section class="panel">
      <div class="panel-toolbar row spread">
        <h2>
          任务文书　
          <span class="hint">{{ visible.length }} 篇</span>
        </h2>
        <div class="row">
          <input placeholder="搜索任务、文书或案号" v-model="filter" @input="page = 1" />
          <select v-model="stage" @change="page = 1">
            <option value="">全部阶段</option>
            <option v-for="(title, k) in stages" :value="k" :key="k">{{ title }}</option>
          </select>
        </div>
      </div>
      <div class="scroll">
        <table>
          <thead>
            <tr>
              <th>任务 / 文书</th>
              <th>绑定指南</th>
              <th>当前阶段</th>
              <th>阶段进度</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="r in visible.slice((page - 1) * 10, page * 10)" :key="r.td_id">
              <td>
                <strong>{{ r.task_title }}</strong>
                <p class="hint">{{ r.title }} · {{ r.case_no }}</p>
              </td>
              <td>
                <button class="plain" @click="read(r)">
                  {{ r.set_id && !r.confirmed_at ? '学习并确认' : r.guide_title }}
                </button>
              </td>
              <td>
                <span class="tag" :class="{ good: r.final_id }">{{ stages[r.stage] }}</span>
              </td>
              <td>
                <template v-if="['GRAPH', 'FINAL'].includes(r.stage)">
                  {{ r.task_complete ? '任务已定稿' : r.final_id ? '本篇已定稿' : '待复核图示' }}
                </template>
                <template v-else>
                  <span class="hint">
                    {{ r.mine ? '我已提交 · ' : '' }}{{ r.submitted }} / {{ r.assigned }} 人已交
                  </span>
                  <div class="bar">
                    <i :style="{ width: (100 * r.submitted) / r.assigned + '%' }" />
                  </div>
                </template>
              </td>
              <td>
                <div class="row">
                  <button class="plain" @click="feedback(r)">反馈</button>
                  <RouterLink
                    v-if="r.set_id && r.confirmed_at"
                    class="button small primary"
                    :to="'/work/' + r.task_id + '/' + r.document_id + '/' + r.set_id"
                  >
                    {{ r.final_id ? '个人对照' : '进入工作台' }}
                  </RouterLink>
                  <RouterLink
                    v-if="r.member_role === 'REVIEWER'"
                    class="button small primary"
                    :to="'/review/' + r.task_id + '/' + r.document_id"
                  >
                    比对与裁定
                  </RouterLink>
                  <RouterLink
                    v-if="r.final_id && !r.set_id"
                    class="button small"
                    :to="'/results/' + r.final_id"
                  >
                    查看成果
                  </RouterLink>
                  <span v-if="!r.member_role && !r.final_id" class="hint">等待阶段确认</span>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <p class="wait" v-if="!visible.length">
        {{ loading ? '正在读取任务…' : '没有符合条件的任务文书' }}
      </p>
      <div class="panel-toolbar row spread" v-if="visible.length > 10">
        <button class="button small" :disabled="page === 1" @click="page--">上一页</button>
        第 {{ page }} 页
        <button class="button small" :disabled="page * 10 >= visible.length" @click="page++">
          下一页
        </button>
      </div>
    </section>
  </div>
</template>
