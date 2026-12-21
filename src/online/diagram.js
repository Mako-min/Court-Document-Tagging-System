// 坐标、换行和箭头都使用同一套 SVG 单位，预览和导出共用布局。
const margin = 14;
const cardWidth = 244;
const gap = 216;
const right = margin + cardWidth + gap;
const width = right + cardWidth + margin;
const spacing = 16;

// 按全角字宽换行，不拆开生僻字。长原文仍可在卡片提示中完整查看。
function wrap(text, limit, maxLines = Infinity) {
  const lines = [];
  let line = '';
  let used = 0;
  for (const ch of text.replace(/[\r\n\t ]+/g, ' ').trim()) {
    const size = /[0-9 .,;:'"()-]/.test(ch) ? 0.6 : 1;
    // 给行末标点留出一个字的位置，避免句号单独换到下一行。
    const extra = /[，。；：、！？）》」”’]/.test(ch) ? 1 : 0;
    if (used + size > limit + extra) {
      if (lines.length + 1 === maxLines) {
        line = Array.from(line).slice(0, -2).join('') + '…';
        break;
      }
      lines.push(line);
      line = '';
      used = 0;
    }
    line += ch;
    used += size;
  }
  return [...lines, line];
}

function describe(relation) {
  const sources = relation.objects.filter((o) => o.role === 'source').map((o) => o.object_id);
  const target = relation.objects.find((o) => o.role === 'target')?.object_id;
  return { sources, target, summary: `${sources.join(' + ')} ${relation.type} ${target}` };
}

export function argumentLayout({ elements = [], relations = [] }) {
  const objects = new Map([...elements, ...relations].map((item) => [item.id, item]));
  const linked = new Set();
  const cards = [];
  const arrows = [];
  let y = margin;

  function card(id, role, x) {
    const item = objects.get(id);
    const text = item?.objects ? describe(item).summary : item?.text || '未找到引用对象';
    const heading = wrap(`${id}　${role}`, 10);
    const lines = wrap(text, 11, 6);
    const labels = new Set([id, role, item?.type, item?.subtype].filter(Boolean));
    const title = [...labels].join(' · ') + '\n' + text;
    const height = 98 + (heading.length - 1) * 25 + (lines.length - 1) * 26;
    const box = { id, role, title, heading, lines, x, width: cardWidth, height };
    cards.push(box);
    return box;
  }

  // 每条关系独占一行。角色取自本条关系，同一要素在下一条中可以换角色。
  for (const relation of relations) {
    const { sources, target, summary } = describe(relation);
    if (!sources.length || !target) continue;
    const from = sources.map((id) => card(id, '前提', margin));
    const to = card(target, '结论', right);
    for (const id of [...sources, target]) linked.add(id);
    const label = wrap(`${relation.id}　${relation.type}`, 8);
    const leftHeight = from.reduce((h, box) => h + box.height + spacing, -spacing);
    const height = Math.max(leftHeight, to.height, 98 + (label.length - 1) * 50);
    const center = y + height / 2;
    let top = center - leftHeight / 2;
    for (const box of from) {
      box.y = top;
      top += box.height + spacing;
    }
    to.y = center - to.height / 2;
    const start = margin + cardWidth;
    const joint = start + (from.length > 1 ? 30 : 0);
    // 组合关系的多个来源先汇合，再用一个箭头指向共同结论。
    const branches = [];
    if (from.length > 1) {
      const rows = from.map((box) => box.y + box.height / 2);
      for (const row of rows) branches.push(`M${start} ${row} H${joint}`);
      branches.push(`M${joint} ${rows[0]} V${rows.at(-1)}`);
    }
    arrows.push({
      id: relation.id,
      summary,
      label,
      x: (joint + right) / 2,
      y: center,
      path: [...branches, `M${joint} ${center} H${right - 16}`].join(' '),
      tip: right - 4,
    });
    y += height + 2 * spacing;
  }

  // 独立要素保留原标注类型，不给它们推断前提或结论角色。
  const separate = elements.filter((e) => !linked.has(e.id));
  const separateY = separate.length && arrows.length ? y : null;
  if (separateY !== null) y += 22;
  for (let i = 0; i < separate.length; i += 2) {
    const row = separate.slice(i, i + 2).map((e, j) => card(e.id, e.type, j ? right : margin));
    for (const box of row) box.y = y;
    y += Math.max(...row.map((box) => box.height)) + spacing;
  }
  return { width, height: y + 24, cards, arrows, separateY };
}
