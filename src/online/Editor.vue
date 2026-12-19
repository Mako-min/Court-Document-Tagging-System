<script setup>
import { computed, reactive, ref, watch } from 'vue';
import { nextId } from '../utils/annotation';
import Diagram from './Diagram.vue';
import { tell } from './api';
const props = defineProps({
  body: String,
  defs: Object,
  stage: String,
  modelValue: Object,
  guide: String,
  cut: Array,
  locked: Boolean,
});
const emit = defineEmits(['update:modelValue']);
const data = computed(() => props.modelValue);
const text = ref(),
  selected = ref(),
  focus = ref(''),
  editId = ref(''),
  history = ref([]),
  future = ref([]);
const form = reactive({ category: '命题', type: '', subtype: null, kind: '', refs: [] });
const types = computed(() => props.defs.categories[form.category] || []);
const subs = computed(() => props.defs.subtypes[form.type] || []);
const rules = computed(() => props.defs.relation_types);
const rule = computed(() => rules.value[form.kind]);
watch(types, () => (form.type = types.value[0]), { immediate: true });
watch(subs, () => (form.subtype = subs.value[0] || null), { immediate: true });
watch(rules, () => (form.kind = rules.value['支持'] ? '支持' : Object.keys(rules.value)[0]), {
  immediate: true,
});
watch(
  rule,
  () => {
    form.refs = Array(rule.value?.arity || 2).fill('');
  },
  { immediate: true },
);
const chars = computed(() => Array.from(props.body));
const parts = computed(() => {
  const ends = new Set([
    0,
    chars.value.length,
    ...(props.cut || []),
    ...(data.value.boundaries || []),
  ]);
  const elements = data.value.elements || [];
  for (const e of elements) {
    ends.add(e.start);
    ends.add(e.end);
  }
  const bounds = Array.from(ends).sort((a, b) => a - b);
  return bounds
    .slice(1)
    .map((end, i) => ({
      start: bounds[i],
      end,
      value: chars.value.slice(bounds[i], end).join(''),
      boundary: (props.cut || data.value.boundaries || []).includes(end),
      ids: elements.filter((e) => e.start <= bounds[i] && e.end >= end).map((e) => e.id),
    }));
});
function select() {
  const s = window.getSelection();
  if (!s.rangeCount) return;
  const range = s.getRangeAt(0);
  if (!text.value.contains(range.commonAncestorContainer)) return;
  const before = range.cloneRange();
  before.selectNodeContents(text.value);
  before.setEnd(range.startContainer, range.startOffset);
  const start = Array.from(before.toString()).length,
    end = start + Array.from(range.toString()).length;
  if (props.stage === 'CUT') {
    if (end > 0 && end < chars.value.length) selected.value = { end };
    return;
  }
  if (start < end) selected.value = { start, end, text: chars.value.slice(start, end).join('') };
}
function change(patch) {
  history.value = [...history.value.slice(-29), data.value];
  future.value = [];
  emit('update:modelValue', { ...data.value, ...patch });
}
function undo(from, to) {
  if (!from.length) return;
  to.push(data.value);
  emit('update:modelValue', from.pop());
  selected.value = null;
  editId.value = '';
}
function toggle(end) {
  const cuts = data.value.boundaries;
  change({
    boundaries: cuts.includes(end)
      ? cuts.filter((x) => x !== end)
      : [...cuts, end].sort((a, b) => a - b),
  });
}
function mark() {
  if (!selected.value?.text?.trim()) return tell('请先在原文中选中文字');
  const id = editId.value || nextId(data.value.elements, 'P');
  const item = {
    id,
    ...selected.value,
    category: form.category,
    type: form.type,
    subtype: form.subtype,
  };
  change({
    elements: [...data.value.elements.filter((e) => e.id !== id), item].sort(
      (a, b) => a.start - b.start,
    ),
  });
  editId.value = '';
  selected.value = null;
  focus.value = id;
}
function locate(e) {
  focus.value = e.id;
  const index = parts.value.findIndex((p) => p.ids.includes(e.id));
  text.value.children[index]?.scrollIntoView({ block: 'nearest' });
}
async function edit(e) {
  locate(e);
  editId.value = e.id;
  selected.value = { start: e.start, end: e.end, text: e.text };
  form.category = e.category;
  await Promise.resolve();
  form.type = e.type;
  await Promise.resolve();
  form.subtype = e.subtype;
}
function choices(i) {
  const slot = rule.value.objects[Math.max(0, i + rule.value.arity - form.refs.length)];
  return [...data.value.elements, ...data.value.relations].filter((o) =>
    o.objects
      ? slot.object_type !== 'element'
      : slot.object_type !== 'relation' &&
        (!slot.category || slot.category === o.category) &&
        (!slot.types || slot.types.includes(o.type)),
  );
}
function link() {
  if (form.refs.some((x) => !x) || new Set(form.refs).size !== form.refs.length)
    return tell('请选择不同的起点和终点');
  const objects = form.refs.map((id, i) => ({
    object_id: id,
    object_type: data.value.elements.some((e) => e.id === id) ? 'element' : 'relation',
    role: i === form.refs.length - 1 ? 'target' : 'source',
  }));
  change({
    relations: [
      ...data.value.relations,
      {
        id: nextId(data.value.relations, 'R'),
        type: form.kind,
        direction: rule.value.direction,
        objects,
      },
    ],
  });
  form.refs = Array(rule.value.arity).fill('');
}
function remove(id) {
  if (data.value.relations?.some((r) => r.objects.some((o) => o.object_id === id)))
    return tell('请先移除引用此对象的关系');
  change({
    elements: data.value.elements.filter((e) => e.id !== id),
    relations: data.value.relations?.filter((r) => r.id !== id),
  });
}
</script>
<template>
  <div class="split">
    <section class="box stack">
      <div class="row spread">
        <h2>裁判理由</h2>
        <span class="hint">{{ chars.length }} 码点 · {{ guide }}</span>
      </div>
      <div ref="text" class="reading" @mouseup="select" @keyup="select" @touchend="select">
        <component
          v-for="p in parts"
          :key="p.start"
          :is="p.ids.length ? 'mark' : 'span'"
          :class="{ boundary: p.boundary, focus: p.ids.includes(focus) }"
        >
          {{ p.value }}
        </component>
      </div>
      <details>
        <summary>核对指南与关系规则</summary>
        <pre class="copy">{{ defs }}</pre>
      </details>
      <Diagram v-if="data.relations?.length" :data="data" :guide="guide" />
    </section>
    <section class="stack">
      <div v-if="!locked" class="row">
        <button class="button small" :disabled="!history.length" @click="undo(history, future)">
          撤销
        </button>
        <button class="button small" :disabled="!future.length" @click="undo(future, history)">
          重做
        </button>
        <span class="hint">保留最近 30 步</span>
      </div>
      <div v-if="stage === 'CUT'" class="box stack">
        <h2>切割边界</h2>
        <p class="hint">在原文点选或选中一段文字，将选区末尾设为边界。再次点击边界编号可移除。</p>
        <button class="button" :disabled="!selected || locked" @click="toggle(selected.end)">
          切换边界 {{ selected?.end }}
        </button>
        <button
          class="button"
          :disabled="locked"
          @click="
            change({
              boundaries: chars.flatMap((c, i) =>
                '。！？；'.includes(c) && i < chars.length - 1 ? [i + 1] : [],
              ),
            })
          "
        >
          按句末标点预切割
        </button>
        <div class="row">
          <button
            class="button small"
            v-for="b in data.boundaries"
            :key="b"
            :disabled="locked"
            @click="toggle(b)"
          >
            {{ b }} ×
          </button>
        </div>
        <div v-for="(end, i) in [...data.boundaries, chars.length]" :key="end" class="item">
          {{ i + 1 }}　{{ chars.slice(data.boundaries[i - 1] || 0, end).join('') }}
        </div>
      </div>
      <template v-else>
        <div class="box stack">
          <h2>
            {{ stage === 'RELATION' ? '复核要素 · 只读' : '要素标注' }}　{{ data.elements.length }}
          </h2>
          <template v-if="stage !== 'RELATION' && !locked">
            <div class="strip">
              {{ selected?.text || '在左侧原文中选中文字，再指定类别与类型。' }}
              <small v-if="selected">[{{ selected.start }}, {{ selected.end }})</small>
            </div>
            <div class="row">
              <select v-model="form.category">
                <option v-for="(_, c) in defs.categories" :key="c">{{ c }}</option>
              </select>
              <select v-model="form.type">
                <option v-for="t in types" :key="t">{{ t }}</option>
              </select>
              <select v-if="subs.length" v-model="form.subtype">
                <option v-for="s in subs" :key="s">{{ s }}</option>
              </select>
              <button class="button primary" @click="mark">
                {{ editId ? '更新 ' + editId : '添加要素' }}
              </button>
              <button
                class="plain"
                v-if="editId"
                @click="
                  editId = '';
                  selected = null;
                "
              >
                取消
              </button>
            </div>
          </template>
          <div
            v-for="e in data.elements"
            :key="e.id"
            class="item"
            :class="{ selected: focus === e.id }"
          >
            <div class="row spread">
              <button class="plain" @click="locate(e)">
                {{ e.id }} · {{ e.type }} {{ e.subtype }}　[{{ e.start }}, {{ e.end }})
              </button>
              <div v-if="stage !== 'RELATION' && !locked">
                <button class="plain" @click="edit(e)">编辑</button>
                <button class="plain" @click="remove(e.id)">移除</button>
              </div>
            </div>
            {{ e.text }}
          </div>
        </div>
        <div v-if="stage !== 'ELEMENT'" class="box stack">
          <h2>论证关系　{{ data.relations.length }}</h2>
          <template v-if="!locked">
            <select v-model="form.kind">
              <option v-for="(_, k) in rules" :key="k">{{ k }}</option>
            </select>
            <label v-for="(_, i) in form.refs" :key="i">
              {{ i === form.refs.length - 1 ? '终点 · 结论' : '起点 · 前提' }}
              <select v-model="form.refs[i]">
                <option value="">选择对象</option>
                <option v-for="o in choices(i)" :value="o.id" :key="o.id">
                  {{ o.id }} · {{ o.text || o.type }}
                </option>
              </select>
            </label>
            <button class="button" v-if="rule?.variadic" @click="form.refs.unshift('')">
              增加一个起点
            </button>
            <button class="button primary" @click="link">建立关系</button>
          </template>
          <div v-for="r of data.relations" :key="r.id" class="item row spread">
            <span>
              {{ r.id }} ·
              {{
                r.objects
                  .slice(0, -1)
                  .map((o) => o.object_id)
                  .join(' + ')
              }}　{{ r.type }} → {{ r.objects.at(-1).object_id }}
            </span>
            <button class="plain" v-if="!locked" @click="remove(r.id)">移除</button>
          </div>
        </div>
      </template>
    </section>
  </div>
</template>
