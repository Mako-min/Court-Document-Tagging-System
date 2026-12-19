import test from 'node:test';
import assert from 'node:assert/strict';
import { segments, sentenceCuts, offsetFromDOM } from '../src/utils/segmentation.js';

test('按句号分段，末尾不产生空段', () => {
  const body = '被告已签收货物。被告应支付货款。';
  assert.deepEqual(sentenceCuts(body, []), [8]);
  assert.deepEqual(
    segments(body, [8]).map((s) => s.text),
    ['被告已签收货物。', '被告应支付货款。'],
  );
});
test('保留手动分段、连续标点、引号、换行和原始空格', () => {
  const body = '甲，乙。“丙？！”\r\n𠮷。  ';
  const cuts = sentenceCuts(body, [2]);
  assert.deepEqual(
    segments(body, cuts).map((s) => s.text),
    ['甲，', '乙。', '“丙？！”\r\n', '𠮷。  '],
  );
  assert.deepEqual(sentenceCuts(body, cuts), cuts);
  assert.equal(
    segments(body, cuts)
      .map((s) => s.text)
      .join(''),
    body,
  );
});
test('生僻字、表情与 DOM 位置按码点换算', () => {
  const body = '甲𠮷😀。乙。';
  assert.equal(offsetFromDOM(body, 2), 1);
  assert.equal(offsetFromDOM(body, 5), 3);
  assert.deepEqual(sentenceCuts(body, []), [4]);
  assert.equal(segments(body, [4])[1].text, '乙。');
});
