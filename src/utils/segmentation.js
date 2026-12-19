// 接口位置是 Unicode 码点。只在与 DOM 交互时换算成 UTF-16 下标。
export function segments(body, boundaries) {
  const chars = Array.from(body);
  let start = 0;
  return [...boundaries, chars.length].map((end) => {
    const part = { start, end, text: chars.slice(start, end).join('') };
    start = end;
    return part;
  });
}

export function sentenceCuts(body, existing) {
  const cuts = new Set(existing);
  for (const { start, text } of segments(body, existing)) {
    const chars = Array.from(text);
    let hasWords = false;
    for (let i = 0; i < chars.length; i++) {
      if (!/\s/u.test(chars[i])) hasWords = true;
      if (!hasWords || !'。！？；!?'.includes(chars[i])) continue;
      while (i + 1 < chars.length && '。！？；!?」』”’）】'.includes(chars[i + 1])) i++;
      while (i + 1 < chars.length && /\s/u.test(chars[i + 1])) i++;
      if (i + 1 < chars.length) cuts.add(start + i + 1);
      hasWords = false;
    }
  }
  return [...cuts].sort((a, b) => a - b);
}

export function offsetFromDOM(text, offset) {
  // 部分浏览器在代理对中间返回光标位置。
  if (offset > 0 && offset < text.length && /[\uDC00-\uDFFF]/.test(text[offset])) offset--;
  return Array.from(text.slice(0, offset)).length;
}
