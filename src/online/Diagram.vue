<script setup>
import { computed, ref, useId } from 'vue';
import { downloadFile } from '../utils/annotation';
const props = defineProps({ data: Object, guide: String });
const svg = ref(),
  zoom = ref(1),
  frame = ref(),
  arrow = 'end' + useId();
const nodes = computed(() => [...(props.data.elements || []), ...(props.data.relations || [])]);
const height = computed(() => 76 + Math.max(1, nodes.value.length) * 88);
const edges = computed(() =>
  (props.data.relations || []).flatMap((r, i) =>
    r.objects.map((o) => {
      const a = nodes.value.findIndex((n) => n.id === o.object_id),
        b = props.data.elements.length + i;
      const [from, to] = o.role === 'source' ? [a, b] : [b, a];
      const x = 508 + (i % 8) * 24 + (o.role === 'target' ? 12 : 0),
        y = 83 + from * 88,
        z = 83 + to * 88;
      return {
        path: `M462 ${y - 7} H${x} V${z + 7} H463`,
        color: o.role === 'source' ? '#3f72c2' : '#168579',
      };
    }),
  ),
);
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
  const scale = format === 'png' ? Math.min(1, 30000 / height.value) : 1;
  el.setAttribute('width', String(Math.ceil(720 * scale)));
  el.setAttribute('height', String(Math.ceil(height.value * scale)));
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
  ctx.fillRect(0, 0, 720, height.value);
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
      <span class="hint">蓝线为前提，绿线指向结论</span>
      <button class="button small" @click="zoom = Math.max(0.4, zoom - 0.2)">−</button>
      <button class="plain" @click="zoom = 1">{{ Math.round(zoom * 100) }}%</button>
      <button class="button small" @click="zoom = Math.min(4, zoom + 0.2)">＋</button>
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
      <svg
        xmlns="http://www.w3.org/2000/svg"
        ref="svg"
        :viewBox="'0 0 720 ' + height"
        :width="zoom * 100 + '%'"
        font-family="Microsoft YaHei, sans-serif"
        font-size="15"
        fill="#274268"
        role="img"
        aria-label="论证关系图"
      >
        <defs>
          <marker :id="arrow" markerWidth="6" markerHeight="6" refX="5" refY="3" orient="auto">
            <path d="M0 0L6 3L0 6Z" fill="#345578" />
          </marker>
        </defs>
        <text x="14" y="24">指南 {{ guide }} · 论证结构</text>
        <g v-for="(n, i) in nodes" :key="n.id" :transform="'translate(12 ' + (46 + 88 * i) + ')'">
          <title>{{ n.text || n.type }}</title>
          <rect
            width="450"
            height="74"
            rx="9"
            :fill="n.objects ? '#e1f4ef' : '#eef4ff'"
            :stroke="n.objects ? '#7cbcac' : '#9fbce7'"
          />
          <text x="14" y="27" font-weight="600">
            {{ n.id }} · {{ n.type }} {{ n.subtype || '' }}
          </text>
          <text x="14" y="54">
            {{
              n.objects
                ? n.objects.map((o) => o.object_id).join(' → ')
                : Array.from(n.text).slice(0, 27).join('') +
                  (Array.from(n.text).length > 27 ? '…' : '')
            }}
          </text>
        </g>
        <path
          v-for="(e, i) in edges"
          :key="i"
          :d="e.path"
          :stroke="e.color"
          stroke-width="2"
          fill="none"
          :marker-end="'url(#' + arrow + ')'"
        />
      </svg>
    </div>
  </div>
</template>
