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

import {countEnvelopes, isEnvelope, mask, maskDeep} from '../src/index.js';

/**
 * 一个合法的信封。
 *
 * 六段：_mask | mode | nonce | cipher | mac | mask
 */
const ENVELOPE = '_mask|MODERN|bm9uY2U|Y2lwaGVy|bWFj|138****5678';

test('mask：从信封取第六段', () => {
  assert.equal(mask(ENVELOPE), '138****5678');
});

test('mask：非信封原样返回', () => {
  assert.equal(mask('13812345678'), '13812345678');
  assert.equal(mask('hello'), 'hello');
  assert.equal(mask(''), '');
});

test('mask：非字符串原样返回', () => {
  assert.equal(mask(null), null);
  assert.equal(mask(undefined), undefined);
  assert.equal(mask(42), 42);
  assert.equal(mask(true), true);
  assert.deepEqual(mask({ a: 1 }), { a: 1 });
});

test('mask：段数不对不当信封', () => {
  // 少了段
  assert.equal(mask('_mask|MODERN|nonce|cipher|mac'), '_mask|MODERN|nonce|cipher|mac');
  // 多了段
  assert.equal(mask('_mask|MODERN|a|b|c|d|e'), '_mask|MODERN|a|b|c|d|e');
  // 前缀不对
  assert.equal(mask('_st:|MODERN|a|b|c|d'), '_st:|MODERN|a|b|c|d');
});

test('mask：掩码段为空时返回空串', () => {
  assert.equal(mask('_mask|MODERN|a|b|c|'), '');
});

test('mask：掩码段本身含竖线时被截断', () => {
  // 信封格式的固有限制：掩码里不能有 |
  const value = '_mask|MODERN|a|b|c|x|y';
  assert.equal(mask(value), value, '七段说明不是合法信封，原样返回');
});

test('isEnvelope：识别合法信封', () => {
  assert.equal(isEnvelope(ENVELOPE), true);
  assert.equal(isEnvelope('_mask|MODERN|a|b|c|'), true);
});

test('isEnvelope：拒绝其他形态', () => {
  assert.equal(isEnvelope('13812345678'), false);
  assert.equal(isEnvelope('_st:abc'), false);
  assert.equal(isEnvelope('_mask|too|few'), false);
  assert.equal(isEnvelope(''), false);
  assert.equal(isEnvelope(null), false);
  assert.equal(isEnvelope(42), false);
});

test('maskDeep：对象里的信封被替换', () => {
  const input = {
    mobile: ENVELOPE,
    name: 'alice',
    idCard: '_mask|GM|a|b|c|1101**********1234'
  };

  const output = maskDeep(input);

  assert.equal(output.mobile, '138****5678');
  assert.equal(output.idCard, '1101**********1234');
  assert.equal(output.name, 'alice');
});

test('maskDeep：不改动原对象', () => {
  const input = { mobile: ENVELOPE };
  const output = maskDeep(input);

  assert.equal(input.mobile, ENVELOPE, '原对象必须保持不变，回传时要用它');
  assert.notEqual(output.mobile, ENVELOPE);
});

test('maskDeep：处理嵌套对象与数组', () => {
  const input = {
    user: { mobile: ENVELOPE },
    list: [{ name: ENVELOPE }, 'plain']
  };

  const output = maskDeep(input);

  assert.equal(output.user.mobile, '138****5678');
  assert.equal(output.list[0].name, '138****5678');
  assert.equal(output.list[1], 'plain');
});

test('maskDeep：循环引用不会无限递归', () => {
  const a = { mobile: ENVELOPE };
  a.self = a;

  // 深度上限兜底，不抛异常就是通过
  const output = maskDeep(a);
  assert.equal(output.mobile, '138****5678');
});

test('maskDeep：null 与标量原样返回', () => {
  assert.equal(maskDeep(null), null);
  assert.equal(maskDeep(42), 42);
  assert.equal(maskDeep('plain'), 'plain');
});

test('countEnvelopes：统计所有层级的信封', () => {
  const data = {
    mobile: ENVELOPE,
    user: { idCard: ENVELOPE },
    list: [ENVELOPE, ENVELOPE],
    plain: 'text'
  };

  assert.equal(countEnvelopes(data), 4);
});

test('countEnvelopes：没有信封时返回 0', () => {
  assert.equal(countEnvelopes({ a: 1, b: 'text' }), 0);
  assert.equal(countEnvelopes(null), 0);
});

test('展示与回传分离：maskDeep 的结果不能回传', () => {
  const fromBackend = { mobile: ENVELOPE, nickname: 'alice' };

  // 展示用处理过的副本
  const forDisplay = maskDeep(fromBackend);
  assert.equal(forDisplay.mobile, '138****5678');

  // 回传用原始对象——信封完整，后端才能还原
  assert.equal(fromBackend.mobile, ENVELOPE);
  assert.equal(isEnvelope(fromBackend.mobile), true);

  // 如果误把展示结果回传，后端只会看到掩码，会当成"用户没改"
  assert.equal(isEnvelope(forDisplay.mobile), false);
});
