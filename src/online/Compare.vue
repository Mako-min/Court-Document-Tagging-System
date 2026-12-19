<script setup>
import { computed } from 'vue';
import Diagram from './Diagram.vue';
const props = defineProps({ left: Object, right: Object, guide: String });
function describe(data) {
  const index = new Map(data.elements.map((e) => [e.id, e]));
  const rel = new Map((data.relations || []).map((r) => [r.id, r]));
  const memo = new Map();
  function label(id, depth = 0) {
    if (memo.has(id)) return memo.get(id);
    const e = index.get(id);
    if (e)
      return (
        '[' + e.start + ', ' + e.end + ') ' + e.text + ' · ' + e.type + ' ' + (e.subtype || '')
      );
    const r = rel.get(id);
    if (!r || depth > 100) return id;
    const result =
      r.type +
      ' (' +
      r.objects.map((o) => o.role + ' ' + label(o.object_id, depth + 1).slice(0, 150)).join(' → ') +
      ')';
    memo.set(id, result);
    return result;
  }
  return [...index.keys(), ...rel.keys()].map((k) => label(k));
}
const sides = computed(() => [describe(props.left), describe(props.right)]);
</script>
<template>
  <div class="split">
    <div class="box stack" v-for="(items, i) in sides" :key="i">
      <h2>{{ i ? '参考结果' : '个人提交' }}</h2>
      <div
        v-for="(item, j) in items"
        :key="j"
        class="item"
        :class="{ warn: !sides[1 - i].includes(item) }"
      >
        {{ item }}
      </div>
      <Diagram v-if="right.relations" :data="i ? right : left" :guide="guide" />
    </div>
  </div>
</template>
