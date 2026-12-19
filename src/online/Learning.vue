<script setup>
import { ref, onMounted } from 'vue';
import { useRoute, onBeforeRouteLeave } from 'vue-router';
import { api, user, tell, pretty } from './api';
import Diagram from './Diagram.vue';
import Editor from './Editor.vue';
import Compare from './Compare.vue';
const trial = useRoute().path === '/trial',
  role = user.value.role;
const items = ref([]),
  imports = ref([]),
  students = ref([]),
  preview = ref(),
  material = ref(),
  title = ref(''),
  members = ref([]),
  current = ref(),
  answer = ref(),
  ack = ref(false),
  dirty = ref(false),
  busy = ref(false);
async function load() {
  if (trial) {
    items.value = await api('/trials');
    return;
  }
  if (role !== 'ADMIN') items.value = await api('/exercises');
  if (['ADMIN', 'TEACHER'].includes(role)) imports.value = await api('/imports');
  if (role === 'TEACHER') students.value = await api('/users');
}
onMounted(load);
async function inspect(file) {
  preview.value = null;
  if (!file || !file.name.toLowerCase().endsWith('.json')) throw Error('请选择 JSON 成果文件');
  const data = JSON.parse(
    new TextDecoder('utf-8', { fatal: true }).decode(await file.arrayBuffer()),
  );
  await api('/imports', data);
  preview.value = data;
}
async function persist() {
  await api('/imports?confirm=true', preview.value);
  preview.value = null;
  await load();
  tell('已新建独立导入记录');
}
async function publish() {
  await api('/exercises', {
    title: title.value,
    members: members.value,
    import_id: material.value.import_id,
    confirmed: true,
  });
  material.value = null;
  members.value = [];
  title.value = '';
  await load();
  tell('已发布练习');
}
function open(item) {
  current.value = item;
  answer.value = item.attempt?.snapshot || item.snapshot || { elements: [], relations: [] };
  ack.value = false;
  dirty.value = false;
}
function leave() {
  return !dirty.value || confirm('作答尚未保存，确认离开？');
}
onBeforeRouteLeave(leave);
async function save(submit) {
  if (busy.value || (submit && !confirm('确认提交当前作答？提交后不可修改。'))) return;
  busy.value = true;
  try {
    const item = current.value;
    if (trial) await api('/trials/' + item.trial_id, { ...answer.value, ack: ack.value });
    else
      item.attempt = await api(
        '/exercises/' + item.exercise_id + '/answer',
        { ...answer.value, submit, expected_revision: item.attempt?.revision || 0 },
        'PUT',
      );
    dirty.value = false;
    await load();
    if (submit) current.value = null;
    tell(submit ? '提交已登记' : '已保存草稿');
  } finally {
    busy.value = false;
  }
}
async function calibrate(item) {
  await api('/trials/' + item.trial_id, { comment: item.comment });
  await load();
  tell('已记录指南校准意见');
}
</script>
<template>
  <div class="stack">
    <div class="row spread">
      <h1>{{ trial ? '试标与指南校准' : role === 'STUDENT' ? '我的练习' : '成果导入与教学' }}</h1>
      <button v-if="current" class="button" @click="leave() && ((current = null), (dirty = false))">
        返回列表
      </button>
    </div>
    <template v-if="current">
      <section class="box stack">
        <h2>{{ current.title }}</h2>
        <details>
          <summary>学习指南与操作方法</summary>
          <p>在原文选中文字，确认类型并添加要素。建立关系时先选前提，再选结论。核对图示后提交。</p>
          <pre class="copy">{{ pretty(current.definitions || current.guide.definitions) }}</pre>
        </details>
        <div class="row">
          <label v-if="trial" class="check">
            <input type="checkbox" v-model="ack" />
            已阅读并理解本版指南
          </label>
          <button v-else class="button" :disabled="busy" @click="save(false)">保存草稿</button>
          <button class="button primary" :disabled="busy || (trial && !ack)" @click="save(true)">
            确认提交
          </button>
          <span class="hint">{{ dirty ? '尚未保存' : '' }}</span>
        </div>
      </section>
      <Editor
        v-if="!trial || ack"
        stage="PRACTICE"
        :locked="busy"
        :body="current.body || current.text"
        :defs="current.definitions || current.guide.definitions"
        :guide="current.guide_id || current.guide.version_id"
        :model-value="answer"
        @update:model-value="
          answer = $event;
          dirty = true;
        "
      />
    </template>
    <template v-else>
      <section class="box stack" v-if="!trial && ['TEACHER', 'ADMIN'].includes(role)">
        <h2>导入定稿 JSON</h2>
        <input
          type="file"
          accept=".json"
          @change="
            inspect($event.target.files[0]);
            $event.target.value = '';
          "
        />
        <div v-if="preview" class="strip stack">
          {{ preview.source_task_id }} / {{ preview.source_document_id }} /
          {{ preview.guide.version_id }} / {{ preview.result_version }}
          <p class="copy">{{ preview.text.content }}</p>
          <Diagram :data="preview" :guide="preview.guide.version_id" />
          <button class="button primary" @click="persist">确认新建独立副本</button>
        </div>
        <label>
          已导入成果
          <select v-model="material">
            <option :value="null">选择成果</option>
            <option v-for="m in imports" :value="m" :key="m.import_id">
              {{ m.snapshot.result_version }} · {{ m.import_id }}
            </option>
          </select>
        </label>
        <div v-if="material" class="split">
          <Diagram :data="material.snapshot" :guide="material.snapshot.guide.version_id" />
          <div class="stack">
            <p class="copy">{{ material.snapshot.text.content }}</p>
            <template v-if="role === 'TEACHER'">
              <label>
                练习名称
                <input v-model="title" />
              </label>
              <div class="row">
                <label class="check" v-for="s of students" :key="s.user_id">
                  <input type="checkbox" v-model="members" :value="s.user_id" />
                  {{ s.display_name }}
                </label>
              </div>
              <button class="button primary" @click="publish">已核对标准图示，发布练习</button>
            </template>
          </div>
        </div>
      </section>
      <div v-if="!items.length" class="box">暂无{{ trial ? '试标任务' : '已发布练习' }}。</div>
      <section class="box stack" v-for="item in items" :key="item.trial_id || item.exercise_id">
        <div class="row spread">
          <h2>{{ item.title }}</h2>
          <span class="hint">{{ item.trial_id || item.exercise_id }}</span>
        </div>
        <template v-if="trial && role === 'ADMIN'">
          <span>已提交 {{ item.count }} 人</span>
          <template v-if="item.count >= 2">
            <details>
              <summary>要素与关系差异</summary>
              <pre class="copy">{{
                pretty([item.elements.differences, item.relations.differences])
              }}</pre>
            </details>
            <p v-if="item.calibration">{{ item.calibration.comment }}</p>
            <div v-else class="row">
              <input v-model="item.comment" placeholder="指南校准意见" />
              <button class="button" @click="calibrate(item)">记录意见</button>
            </div>
          </template>
        </template>
        <template v-else-if="role === 'TEACHER'">
          <div>已提交 {{ item.submitted }} / {{ item.members.length }}</div>
          <details v-for="m in item.members" :key="m.student_id">
            <summary>{{ m.student_id }} · {{ m.attempt_id ? '查看作答' : '未提交' }}</summary>
            <Compare
              v-if="m.snapshot"
              :left="m.snapshot"
              :right="item.standard"
              :guide="item.guide.version_id"
            />
          </details>
        </template>
        <template v-else-if="item.standard">
          <p>已提交 · 橙色为与标准不同的项目</p>
          <Compare
            :left="item.attempt.snapshot"
            :right="item.standard"
            :guide="item.guide.version_id"
          />
        </template>
        <template v-else-if="item.submission_id"><span class="tag">已提交试标</span></template>
        <button v-else class="button primary" @click="open(item)">
          {{ item.attempt ? '继续作答' : '开始学习与标注' }}
        </button>
      </section>
    </template>
  </div>
</template>
