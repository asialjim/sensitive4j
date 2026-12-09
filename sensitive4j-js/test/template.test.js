/*
 * Copyright 2014-2026 <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

import {test} from 'node:test';
import assert from 'node:assert/strict';

import {bindTemplates} from '../src/adapters/template.js';

const ENVELOPE = '_mask|MODERN|bm9uY2U|Y2lwaGVy|bWFj|138****5678';

/**
 * 极简的 DOM 桩。
 *
 * <p>只实现 {@code bindTemplates} 用到的那几个：{@code ownerDocument.createTreeWalker}
 * 与 {@code NodeFilter.SHOW_TEXT}。真 DOM 的行为由本桩模拟——文本节点按顺序返回。
 *
 * @param {string[]} texts 文本节点的内容
 * @returns {object} 容器桩
 */
function container(texts) {
  const nodes = texts.map(text => ({ nodeValue: text }));

  const doc = {
    createTreeWalker: () => {
      let index = -1;
      return {
        nextNode() {
          index += 1;
          return index < nodes.length;
        },
        get currentNode() {
          return nodes[index];
        }
      };
    }
  };

  return { ownerDocument: doc, _nodes: nodes };
}

/**
 * 渲染一组文本。
 *
 * @param {string[]} texts 文本节点内容
 * @param {object}   scope 作用域
 * @param {object}   opts  选项
 * @returns {string[]} 渲染后的文本
 */
function render(texts, scope, opts) {
  const box = container(texts);
  bindTemplates(box, scope, opts);
  return box._nodes.map(node => node.nodeValue);
}

// Node 环境没有全局 NodeFilter
globalThis.NodeFilter = globalThis.NodeFilter || { SHOW_TEXT: 4 };

test('过滤器语法：{{ user.mobile | mask }}', () => {
  const [out] = render(['{{ user.mobile | mask }}'], { user: { mobile: ENVELOPE } });

  assert.equal(out, '138****5678');
});

test('函数语法：{{ mask(user.mobile) }}', () => {
  const [out] = render(['{{ mask(user.mobile) }}'], { user: { mobile: ENVELOPE } });

  assert.equal(out, '138****5678');
});

test('纯路径：{{ user.nickname }}', () => {
  const [out] = render(['{{ user.nickname }}'], { user: { nickname: 'alice' } });

  assert.equal(out, 'alice');
});

test('一行里多个表达式', () => {
  const [out] = render(
    ['{{ user.name }} — {{ user.mobile | mask }}'],
    { user: { name: '张三丰', mobile: ENVELOPE } }
  );

  assert.equal(out, '张三丰 — 138****5678');
});

test('过滤器链', () => {
  const [out] = render(
    ['{{ user.mobile | mask }}'],
    { user: { mobile: ENVELOPE } },
    { filters: { mask: v => 'X' } }
  );

  assert.equal(out, 'X', '自定义过滤器应覆盖内置');
});

test('未知过滤器时保持原值并 warn', () => {
  const warnings = [];
  const original = console.warn;
  console.warn = msg => warnings.push(msg);

  try {
    const [out] = render(['{{ user.mobile | nope }}'], { user: { mobile: ENVELOPE } });

    // 保持原值而不是变成空——至少不丢数据
    assert.equal(out, ENVELOPE);
    assert.equal(warnings.length, 1);
  } finally {
    console.warn = original;
  }
});

test('null 与 undefined 渲染成空串', () => {
  const [out] = render(['[{{ user.missing }}][{{ user.nothing }}]'], { user: {} });

  assert.equal(out, '[][]');
});

test('非信封的值经过 mask 原样输出', () => {
  const [out] = render(['{{ user.mobile | mask }}'], { user: { mobile: '13812345678' } });

  assert.equal(out, '13812345678');
});

test('没有模板的文本节点不动', () => {
  const [out] = render(['plain text'], { user: {} });

  assert.equal(out, 'plain text');
});

test('返回处理的文本节点数', () => {
  const box = container(['{{ user.a }}', 'plain', '{{ user.b }}']);

  assert.equal(bindTemplates(box, { user: { a: 1, b: 2 } }), 2);
});

test('拒绝非 DOM 元素', () => {
  assert.throws(() => bindTemplates(null, {}), TypeError);
  assert.throws(() => bindTemplates({}, {}), TypeError);
});

test('不求值任意代码：模板里的表达式不会被当 JS 执行', () => {
  let executed = false;
  globalThis.__pwned = () => { executed = true; };

  // 这些都不是合法形式，应该原样保留（或渲染成空）而不是执行
  render([
    '{{ __pwned() }}',
    '{{ (function(){ __pwned() })() }}'
  ], {});

  assert.equal(executed, false, 'eval 类求值必须被禁止');

  delete globalThis.__pwned;
});
