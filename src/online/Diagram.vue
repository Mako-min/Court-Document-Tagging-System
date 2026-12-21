<script setup>
import { computed, ref } from 'vue';
import { downloadFile } from '../utils/annotation';
import { argumentLayout } from './diagram';
const props = defineProps({ data: Object, guide: String });
const svg = ref(),
  zoom = ref(1),
  frame = ref();
const layout = computed(() => argumentLayout(props.data));
const caption = computed(() => {
  const { arrows } = layout.value;
  const guide = props.guide ? '指南 ' + props.guide + '　·　' : '';
  if (arrows.length === 1 && arrows[0].summary.length <= 24)
    return guide + '箭头表示 ' + arrows[0].summary + '。';
  return guide + (arrows.length ? `共 ${arrows.length} 条论证关系` : '尚未建立论证关系');
});
let drag;
function stopDrag() {
  drag = null;
}
function begin(e) {
  drag = [e.clientX, e.clientY, frame.value.scrollLeft, frame.value.scrollTop];
  frame.value.setPointerCapture(e.pointerId);
}
function move(e) {
  if (drag) {
    frame.value.scrollLeft = drag[2] + drag[0] - e.clientX;
    frame.value.scrollTop = drag[3] + drag[1] - e.clientY;
  }
}
async function save(name, format) {
  const el = svg.value.cloneNode(true);
  const { width, height } = layout.value;
  const scale = format === 'png' ? Math.min(2, 30000 / height) : 1;
  el.setAttribute('width', String(Math.ceil(width * scale)));
  el.setAttribute('height', String(Math.ceil(height * scale)));
  const xml = new XMLSerializer().serializeToString(el);
  if (format === 'svg') return downloadFile(xml, name + '.svg', 'image/svg+xml');
  const img = new Image();
  img.src = 'data:image/svg+xml;charset=utf-8,' + encodeURIComponent(xml);
  await img.decode();
  const canvas = document.createElement('canvas');
  canvas.width = img.naturalWidth;
  canvas.height = img.naturalHeight;
  const ctx = canvas.getContext('2d');
  ctx.fillStyle = 'white';
  ctx.fillRect(0, 0, canvas.width, canvas.height);
  ctx.drawImage(img, 0, 0);
  const blob = await new Promise((resolve) => canvas.toBlob(resolve, 'image/png'));
  if (!blob) throw Error('图示过大，请导出 SVG');
  downloadFile(blob, name + '.png', 'image/png');
}
defineExpose({ save });
</script>
<template>
  <div class="stack">
    <div class="row">
      <strong>论证图示</strong>
      <span class="hint">箭头从前提指向结论</span>
      <button class="button small" aria-label="缩小图示" @click="zoom = Math.max(0.4, zoom - 0.2)">
        −
      </button>
      <button class="plain" title="重置缩放" @click="zoom = 1">
        {{ Math.round(zoom * 100) }}%
      </button>
      <button class="button small" aria-label="放大图示" @click="zoom = Math.min(4, zoom + 0.2)">
        ＋
      </button>
    </div>
    <div
      class="scroll"
      style="max-height: 480px; cursor: grab; touch-action: none"
      ref="frame"
      @pointerdown="begin"
      @pointermove="move"
      @lostpointercapture="stopDrag"
      @wheel.prevent="zoom = Math.min(4, Math.max(0.4, zoom - Math.sign($event.deltaY) * 0.1))"
    >
      <div style="max-width: 880px; margin: auto">
        <svg
          xmlns="http://www.w3.org/2000/svg"
          ref="svg"
          :viewBox="`0 0 ${layout.width} ${layout.height}`"
          :width="zoom * 100 + '%'"
          style="display: block; margin: auto"
          font-family="Microsoft YaHei, PingFang SC, sans-serif"
          fill="#203c46"
          role="img"
          :aria-label="caption"
        >
          <rect width="100%" height="100%" fill="#fff" />
          <text
            v-if="layout.separateY !== null"
            x="14"
            :y="layout.separateY"
            font-size="15"
            fill="#526b75"
          >
            未参与关系的要素
          </text>
          <g v-for="(n, i) in layout.cards" :key="i" :transform="`translate(${n.x} ${n.y})`">
            <title>{{ n.title }}</title>
            <rect
              :width="n.width"
              :height="n.height"
              rx="6"
              fill="#f2f7f7"
              stroke="#8da6a7"
              stroke-width="1.4"
            />
            <text
              v-for="(line, j) in n.heading"
              :key="'heading' + j"
              x="15"
              :y="32 + j * 25"
              font-weight="700"
              font-size="19"
            >
              {{ line }}
            </text>
            <text
              v-for="(line, j) in n.lines"
              :key="j"
              x="15"
              :y="66 + (n.heading.length - 1) * 25 + j * 26"
              font-size="18"
            >
              {{ line }}
            </text>
          </g>
          <g v-for="e in layout.arrows" :key="e.id" text-anchor="middle">
            <title>{{ e.summary }}</title>
            <path
              :d="e.path"
              stroke="#21695e"
              stroke-width="3.5"
              stroke-linejoin="round"
              fill="none"
            />
            <path :transform="`translate(${e.tip} ${e.y})`" d="M0 0 L-16 -8 V8 Z" fill="#21695e" />
            <text
              v-for="(line, j) in e.label"
              :key="j"
              :x="e.x"
              :y="e.y - 23 - (e.label.length - 1 - j) * 25"
              font-weight="700"
              font-size="20"
            >
              {{ line }}
            </text>
            <text :x="e.x" :y="e.y + 29" font-size="15" fill="#465f65">来源 → 目标</text>
          </g>
          <text
            :x="layout.width / 2"
            :y="layout.height - 16"
            text-anchor="middle"
            font-size="15"
            fill="#526b75"
          >
            {{ caption }}
          </text>
        </svg>
      </div>
    </div>
  </div>
</template>
