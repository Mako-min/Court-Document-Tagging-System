<script setup>
import { computed, ref, nextTick } from 'vue';
import { Scissors, Undo2, Redo2, Merge, WandSparkles, LocateFixed } from '@lucide/vue';
import { segments, sentenceCuts, offsetFromDOM } from '../utils/segmentation';
import { tell } from './api';

const props = defineProps({
  body: { type: String, required: true },
  modelValue: { type: Array, required: true },
  locked: Boolean,
  review: Boolean,
});
const emit = defineEmits(['update:modelValue']);
const pieces = computed(() => segments(props.body, props.modelValue));
const past = ref([]),
  future = ref([]),
  source = ref(),
  preview = ref(),
  active = ref(-1),
  marker = ref(),
  cursor = ref(0);
const total = computed(() => pieces.value.at(-1).end);
const announcement = ref('');
function reveal(container, el) {
  if (!el) return;
  const panel = container.getBoundingClientRect(),
    box = el.getBoundingClientRect();
  if (box.top < panel.top || box.bottom > panel.bottom)
    container.scrollTop += box.top - panel.top - 8;
}
function locate(i) {
  active.value = i;
  reveal(source.value, source.value.querySelector('[data-part="' + i + '"]'));
  if (window.matchMedia('(max-width: 900px)').matches)
    source.value.scrollIntoView({ block: 'center' });
}
async function show(cuts, index, message) {
  marker.value = null;
  active.value = index;
  emit('update:modelValue', cuts);
  announcement.value = message;
  await nextTick();
  if (index >= 0) reveal(preview.value, preview.value.children[index]);
}
function change(cuts, index, message) {
  if (props.locked) return;
  past.value = [...past.value.slice(-29), props.modelValue];
  future.value = [];
  show(cuts, index, message);
}
function restore(from, to, label) {
  if (!from.length || props.locked) return;
  to.push(props.modelValue);
  show(from.pop(), -1, label);
}
function merge(i) {
  if (props.locked || i < 1) return;
  change(
    props.modelValue.filter((_, j) => j !== i - 1),
    i - 1,
    '已合并第 ' + i + ' 段和第 ' + (i + 1) + ' 段',
  );
}
function splitAt(pos) {
  if (props.locked || pos == null) return;
  const i = pieces.value.findIndex((p) => p.start < pos && pos < p.end);
  if (i < 0) return tell('请点击段落内部的两个字之间。点击绿色分隔线可合并。');
  const part = pieces.value[i];
  const chars = Array.from(part.text),
    local = pos - part.start;
  if (!chars.slice(0, local).join('').trim() || !chars.slice(local).join('').trim())
    return tell('每一段都需要有文字，请换个位置。');
  const cuts = props.modelValue.slice();
  cuts.splice(i, 0, pos);
  change(cuts, i + 1, '第 ' + (i + 1) + ' 段已拆为两段');
}
function automatic() {
  const cuts = sentenceCuts(props.body, props.modelValue);
  const added = cuts.length - props.modelValue.length;
  if (!added) return tell('没有可新增的句末分段，可在原文中手动拆分。');
  change(cuts, -1, '已按标点增加 ' + added + ' 处分段');
}
function place(range, pos) {
  const rect = range.getBoundingClientRect(),
    parent = source.value.getBoundingClientRect();
  if (!rect.height) return;
  cursor.value = pos;
  marker.value = {
    top: rect.top - parent.top + source.value.scrollTop + 'px',
    left: rect.left - parent.left + source.value.scrollLeft + 'px',
    height: rect.height + 'px',
  };
}
// 每段只渲染一个文本节点，长文也不必为每个字单独创建 DOM。
function point(event, index) {
  const { clientX: x, clientY: y, currentTarget: span } = event;
  let range;
  if (document.caretPositionFromPoint) {
    const caret = document.caretPositionFromPoint(x, y);
    if (!caret) return;
    range = document.createRange();
    range.setStart(caret.offsetNode, caret.offset);
    range.collapse(true);
  } else range = document.caretRangeFromPoint?.(x, y);
  if (!range || range.startContainer !== span.firstChild) return;
  const part = pieces.value[index];
  const pos = part.start + offsetFromDOM(part.text, range.startOffset);
  if (pos > part.start && pos < part.end) place(range, pos);
  else marker.value = null;
  return pos;
}
function clickText(event, index) {
  if (props.locked || !window.getSelection().isCollapsed) return;
  splitAt(point(event, index));
}
function keyboard(event) {
  if (event.target !== source.value || props.locked) return;
  if (event.key === 'Enter') {
    event.preventDefault();
    if (marker.value) splitAt(cursor.value);
    else tell('先用左右方向键移动到想拆分的位置。');
    return;
  }
  if (!['ArrowLeft', 'ArrowRight'].includes(event.key)) return;
  event.preventDefault();
  const step = event.key === 'ArrowRight' ? 1 : -1;
  let pos = cursor.value + step;
  while (props.modelValue.includes(pos)) pos += step;
  if (pos <= 0 || pos >= total.value) return;
  const i = pieces.value.findIndex((p) => p.end > pos);
  const span = source.value.querySelector('[data-part="' + i + '"]');
  const part = pieces.value[i],
    range = document.createRange();
  range.setStart(
    span.firstChild,
    Array.from(part.text)
      .slice(0, pos - part.start)
      .join('').length,
  );
  range.collapse(true);
  place(range, pos);
  reveal(source.value, range);
}
</script>

<template>
  <section class="cut-workspace stack">
    <div class="cut-intro">
      <span class="cut-symbol"><Scissors :size="21" /></span>
      <div>
        <h2>{{ review ? '核对并调整统一分段' : '把裁判理由拆成意思相对完整的小段' }}</h2>
        <p>
          {{
            review
              ? '从第一份提交开始调整。'
              : '每段尽量只表达一个事实、理由或结论，方便下一步标注。'
          }}只调整分段，原文不会改变。
        </p>
      </div>
    </div>
    <div class="split cut-layout">
      <section class="box stack">
        <div class="row spread">
          <h2>原文分段</h2>
          <button
            class="button small auto"
            :disabled="locked"
            @click="automatic"
            title="保留已有分段，按句末标点补充分段"
          >
            <WandSparkles :size="15" />
            按标点自动分段
          </button>
        </div>
        <p class="how">
          <span class="cursor-sample"></span>
          点击两个字之间拆分
          <span class="divider-sample"></span>
          点击绿线合并
        </p>
        <div
          ref="source"
          class="cut-source"
          tabindex="0"
          aria-label="分段原文。点击文字间隙拆分，也可以按左右方向键移动，再按回车拆分。"
          @keydown="keyboard"
          @pointerleave="marker = null"
          @blur="marker = null"
        >
          <template v-for="(part, i) in pieces" :key="part.start">
            <button
              v-if="i"
              type="button"
              class="cut-divider"
              :disabled="locked"
              :aria-label="'合并第 ' + i + ' 段与第 ' + (i + 1) + ' 段'"
              title="点击合并两段"
              @pointerenter="marker = null"
              @click="merge(i)"
            ></button>
            <span
              :data-part="i"
              :class="{ highlight: active === i }"
              @pointermove="!locked && point($event, i)"
              @pointerleave="marker = null"
              @click="clickText($event, i)"
              v-text="part.text"
            ></span>
          </template>
          <i v-if="marker && !locked" class="cut-marker" :style="marker"></i>
        </div>
        <div class="row spread tools">
          <div class="row">
            <button
              class="button small"
              :disabled="locked || !past.length"
              @click="restore(past, future, '已撤销')"
            >
              <Undo2 :size="15" />
              撤销
            </button>
            <button
              class="button small"
              :disabled="locked || !future.length"
              @click="restore(future, past, '已重做')"
            >
              <Redo2 :size="15" />
              重做
            </button>
          </div>
          <button
            class="plain"
            :disabled="locked || !modelValue.length"
            @click="change([], 0, '已合并为一段')"
          >
            全部合为一段
          </button>
        </div>
        <p class="hint" aria-live="polite">
          {{ announcement || '自动分段会保留你手动添加的分段。' }}
        </p>
      </section>
      <section class="box stack">
        <div class="row spread">
          <h2>{{ review ? '统一分段预览' : '分段预览' }}</h2>
          <span class="tag good" aria-live="polite">共 {{ pieces.length }} 段</span>
        </div>
        <p class="hint">
          {{
            modelValue.length
              ? '点击段落定位到原文，检查每段意思是否完整。'
              : '当前全文为一段。可以先按标点自动分段，再手动调整。'
          }}
        </p>
        <div ref="preview" class="cut-preview stack">
          <article v-for="(part, i) in pieces" :key="part.start" :class="{ current: i === active }">
            <div class="row spread">
              <button class="part-title" @click="locate(i)" title="定位到原文">
                第 {{ i + 1 }} 段
                <LocateFixed :size="14" />
              </button>
              <button v-if="i > 0" class="plain combine" :disabled="locked" @click="merge(i)">
                <Merge :size="14" />
                与上段合并
              </button>
            </div>
            <button class="part-text" @click="locate(i)" title="定位到原文">{{ part.text }}</button>
          </article>
        </div>
        <p class="next" v-if="!review">
          核对后点击「提交个人切割」。裁定者会比对大家的分段，确认统一版本后再开始要素标注。
        </p>
      </section>
    </div>
  </section>
</template>

<style scoped>
.cut-intro {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 17px 20px;
  border-radius: 10px;
  background: #edf4ff;
  border: 1px solid #d8e6fb;
}
.cut-intro h2 {
  font-size: 15px;
  color: #214478;
}
.cut-intro p {
  color: #526d91;
  margin-top: 3px;
}
.cut-symbol {
  display: grid;
  place-items: center;
  width: 40px;
  height: 40px;
  flex: none;
  border-radius: 11px;
  color: #2863be;
  background: white;
}
.live .cut-layout {
  grid-template-columns: minmax(0, 1.23fr) minmax(0, 1fr);
}
.live .auto {
  color: #255db6;
  border-color: #bfd3f6;
  background: #f5f9ff;
}
.how {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  font-size: 13px;
  color: #516683;
  gap: 8px;
}
.cursor-sample,
.divider-sample {
  height: 15px;
  border-left: 2px dashed #3475dd;
}
.divider-sample {
  border-left: 3px solid #0c927a;
  margin-left: 12px;
}
.cut-source {
  position: relative;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  cursor: text;
  min-height: 170px;
  max-height: 50vh;
  overflow: auto;
  font-size: 18px;
  line-height: 2.45;
  letter-spacing: 0.04em;
  padding: 14px 4px;
  border-block: 1px solid #e7edf6;
  touch-action: pan-y;
}
.cut-source .highlight {
  background: #e9f1ff;
  border-radius: 3px;
  box-shadow: 0 2px 0 #b1cdfa;
}
.cut-divider {
  position: relative;
  display: inline-block;
  vertical-align: middle;
  width: 17px;
  height: 32px;
  border: 0;
  padding: 0;
  margin: 0 1px;
  background: #e3f6f1;
  border-radius: 5px;
}
.cut-divider::before {
  content: '';
  display: block;
  width: 3px;
  height: 25px;
  border-radius: 3px;
  margin: auto;
  background: #0c927a;
}
.cut-divider:hover {
  background: #ffedda;
}
.cut-divider:hover::before {
  background: #be6515;
}
.cut-marker {
  pointer-events: none;
  position: absolute;
  border-left: 2px dashed #2563eb;
}
.cut-marker::before {
  content: '';
  position: absolute;
  top: -6px;
  left: -5px;
  border: 4px solid transparent;
  border-top-color: #2563eb;
}
.cut-preview {
  max-height: 51vh;
  overflow: auto;
  padding-right: 4px;
}
.live .cut-preview {
  gap: 12px;
}
.cut-preview article {
  background: #f8fafd;
  border: 1px solid #e0e8f4;
  border-radius: 9px;
  padding: 12px 15px;
}
.cut-preview .current {
  background: #f3f8ff;
  border-color: #8ab3ef;
}
.part-text,
.part-title {
  border: 0;
  padding: 0;
  background: transparent;
}
.part-title,
.combine {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
}
.part-title {
  color: #315e9f;
  font-weight: 600;
}
.part-text {
  display: block;
  font-size: 15px;
  text-align: left;
  line-height: 1.9;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  width: 100%;
  margin-top: 6px;
}
.live .combine {
  color: #246e68;
}
.live .combine:hover,
.part-title:hover {
  text-decoration: underline;
}
.next {
  color: #63738b;
  font-size: 12px;
  line-height: 1.85;
  border-top: 1px solid #e4eaf2;
  padding-top: 14px;
}
@media (max-width: 900px) {
  .live .cut-layout {
    grid-template-columns: 1fr;
  }
  .cut-intro {
    align-items: flex-start;
  }
  .cut-source {
    font-size: 17px;
  }
}
</style>
