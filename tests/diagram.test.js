import test from 'node:test';
import assert from 'node:assert/strict';
import { argumentLayout } from '../src/online/diagram.js';

const elements = [
  { id: 'P1', type: '一般事实判断', text: '被告已签收货物。' },
  { id: 'P2', type: '一般规范判断', subtype: '法律条文', text: '被告应支付货款。' },
];
function relation(id, type, sources, target) {
  return {
    id,
    type,
    objects: [
      ...sources.map((object_id) => ({ object_id, role: 'source' })),
      { object_id: target, role: 'target' },
    ],
  };
}
const support = relation('R1', '支持', ['P1'], 'P2');

test('按关系角色从左到右排列，关系标在箭头上，保留原标注', () => {
  const data = { elements: [...elements].reverse(), relations: [support] };
  const original = structuredClone(data);
  const { cards, arrows } = argumentLayout(data);
  assert.deepEqual(
    cards.map((n) => [n.id, n.role]),
    [
      ['P1', '前提'],
      ['P2', '结论'],
    ],
  );
  assert.equal(arrows.length, 1);
  const [left, right] = cards;
  const [arrow] = arrows;
  assert.equal(arrow.summary, 'P1 支持 P2');
  assert.equal(arrow.label.join(''), 'R1　支持');
  assert.equal(arrow.y, left.y + left.height / 2);
  assert.equal(arrow.y, right.y + right.height / 2);
  assert.ok(left.x + left.width < arrow.x && arrow.x < arrow.tip && arrow.tip < right.x);
  assert.match(right.title, /一般规范判断 · 法律条文/);
  assert.deepEqual(data, original);
});

test('组合关系保留全部前提并汇入同一个结论，长文本不与下一框重叠', () => {
  const text = '𠮷被告已签收货物。'.repeat(20);
  const { cards, arrows } = argumentLayout({
    elements: [...elements, { id: 'P3', type: '事实判断', text }],
    relations: [relation('R2', '组合', ['P3', 'P1'], 'P2')],
  });
  const [a, b, end] = cards;
  assert.equal(a.x, b.x);
  assert.ok(a.y + a.height < b.y);
  assert.ok(a.title.includes(text));
  assert.ok(a.lines.at(-1).endsWith('…'));
  assert.ok(!a.lines.join('').includes('�'));
  assert.equal(arrows.length, 1);
  assert.equal(arrows[0].summary, 'P3 + P1 组合 P2');
  assert.equal(arrows[0].y, end.y + end.height / 2);
  assert.ok(!/undefined|NaN/.test(arrows[0].path));
});

test('同一要素可以换角色，嵌套关系显示被引用关系的内容', () => {
  const { cards, arrows } = argumentLayout({
    elements,
    relations: [support, relation('R2', '反对', ['P2'], 'R1')],
  });
  assert.equal(cards[1].role, '结论');
  assert.equal(cards[2].role, '前提');
  assert.equal(cards[3].lines.join(''), 'P1 支持 P2');
  assert.equal(arrows[1].summary, 'P2 反对 R1');
  assert.ok(cards[2].y > cards[1].y + cards[1].height);
});

test('恰好填满一行时，句号仍与前文同排', () => {
  const text = '双方约定收货后支付货款。';
  const { cards } = argumentLayout({ elements: [{ ...elements[0], text }] });
  assert.deepEqual(cards[0].lines, [text]);
});

test('未关联的要素单独列出，不添加虚构的箭头或论证角色', () => {
  const other = { id: 'N', type: '争议焦点', text: '是否已交付' };
  const { cards, arrows, separateY } = argumentLayout({
    elements: [...elements, other],
    relations: [support],
  });
  assert.equal(arrows.length, 1);
  assert.ok(separateY > cards[0].y + cards[0].height);
  assert.equal(cards[2].role, other.type);
  assert.deepEqual(argumentLayout({ elements }).arrows, []);
});
