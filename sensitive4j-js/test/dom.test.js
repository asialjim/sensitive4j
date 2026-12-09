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

import {maskedField, maskedFields, maskedPayload} from '../src/adapters/dom.js';

const ENVELOPE = '_mask|MODERN|bm9uY2U|Y2lwaGVy|bWFj|138****5678';

/**
 * 最小的 input 桩。
 *
 * @param {*} value 初始值
 * @returns {object} 桩对象
 */
function input(value) {
  return { value };
}

/**
 * 最小的容器桩。
 *
 * @param {object[]} inputs        input 桩列表
 * @param {string[]} sensitiveNames 对应的 data-sensitive 值
 * @returns {object} 容器桩
 */
function container(inputs, sensitiveNames) {
  return {
    querySelectorAll: () => inputs.map((el, i) => ({
      ...el,
      dataset: { sensitive: sensitiveNames[i] },
      // 保留对原始对象的引用
      get value() { return el.value; },
      set value(v) { el.value = v; }
    }))
  };
}

test('maskedField：初始值设成掩码', () => {
  const el = input('');
  maskedField(el, ENVELOPE);

  assert.equal(el.value, '138****5678');
});

test('maskedField：没改过时返回原始信封', () => {
  const el = input('');
  const field = maskedField(el, ENVELOPE);

  // 用户没动
  assert.equal(field.value(), ENVELOPE, '必须返回信封，后端才能还原');
  assert.equal(field.dirty, false);
});

test('maskedField：改过时返回新值', () => {
  const el = input('');
  const field = maskedField(el, ENVELOPE);

  el.value = '13900001111';

  assert.equal(field.value(), '13900001111');
  assert.equal(field.dirty, true);
});

test('maskedField：改回原样后不再算 dirty', () => {
  const el = input('');
  const field = maskedField(el, ENVELOPE);

  el.value = '13900001111';
  assert.equal(field.dirty, true);

  el.value = '138****5678';
  assert.equal(field.dirty, false);
  assert.equal(field.value(), ENVELOPE);
});

test('maskedField：reset 复位', () => {
  const el = input('');
  const field = maskedField(el, ENVELOPE);

  el.value = '13900001111';
  field.reset();

  assert.equal(el.value, '138****5678');
  assert.equal(field.dirty, false);
});

test('maskedField：非信封的值原样作初始值', () => {
  const el = input('');
  const field = maskedField(el, '13812345678');

  assert.equal(el.value, '13812345678');
  assert.equal(field.value(), '13812345678');
});

test('maskedField：null 显示为空串但提交仍是 null', () => {
  const el = input('x');
  const field = maskedField(el, null);

  // 输入框里不能显示 "null"
  assert.equal(el.value, '');
  // 但提交时必须还是 null，不能变成空串
  assert.equal(field.value(), null);
});

test('maskedField：拒绝非 input 参数', () => {
  assert.throws(() => maskedField(null, ENVELOPE), TypeError);
  assert.throws(() => maskedField('not-an-element', ENVELOPE), TypeError);
});

test('maskedField：初始值只算一次，不受外部改动影响', () => {
  const el = input('');
  const field = maskedField(el, ENVELOPE);

  // 有人手动改了 input 的 value 后又改回来
  el.value = '138****5678';
  el.value = '138****5678';

  assert.equal(field.dirty, false);
  assert.equal(field.value(), ENVELOPE);
});

test('maskedFields：按 data-sensitive 批量绑定', () => {
  const mobile = input('');
  const idCard = input('');
  const box = container([mobile, idCard], ['mobile', 'idCard']);

  const fields = maskedFields(box, {
    mobile: ENVELOPE,
    idCard: '_mask|GM|a|b|c|1101**********1234',
    nickname: 'alice'
  });

  assert.deepEqual(Object.keys(fields).sort(), ['idCard', 'mobile']);
  assert.equal(mobile.value, '138****5678');
  assert.equal(idCard.value, '1101**********1234');
});

test('maskedPayload：合并成可提交对象', () => {
  const mobile = input('');
  const idCard = input('');
  const box = container([mobile, idCard], ['mobile', 'idCard']);

  const source = {
    mobile: ENVELOPE,
    idCard: '_mask|GM|a|b|c|1101**********1234',
    nickname: 'alice'
  };

  const fields = maskedFields(box, source);

  // 只改一个
  mobile.value = '13900001111';

  const payload = maskedPayload(source, fields);

  assert.equal(payload.mobile, '13900001111', '改过的用新值');
  assert.equal(payload.idCard, source.idCard, '没改的保持信封');
  assert.equal(payload.nickname, 'alice', '非敏感字段原样');
});

test('maskedPayload：不改动原始对象', () => {
  const mobile = input('');
  const box = container([mobile], ['mobile']);
  const source = { mobile: ENVELOPE };

  const fields = maskedFields(box, source);
  maskedPayload(source, fields);

  assert.equal(source.mobile, ENVELOPE, '原始对象必须保持不变');
});

test('maskedFields：拒绝非容器参数', () => {
  assert.throws(() => maskedFields(null, {}), TypeError);
});
