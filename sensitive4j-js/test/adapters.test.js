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
import {readFileSync} from 'node:fs';
import {fileURLToPath} from 'node:url';
import {dirname, join} from 'node:path';
import vm from 'node:vm';

import {isEnvelope, mask} from '../src/core.js';
import {installVue2, SensitivePlugin, useSensitive as useVueSensitive} from '../src/adapters/vue.js';

const HERE = dirname(fileURLToPath(import.meta.url));

const ENVELOPE = '_mask|MODERN|bm9uY2U|Y2lwaGVy|bWFj|138****5678';

test('Vue 3 插件把 $mask 挂到 globalProperties', () => {
  const app = { config: { globalProperties: {} } };

  SensitivePlugin.install(app);

  assert.equal(typeof app.config.globalProperties.$mask, 'function');
  assert.equal(app.config.globalProperties.$mask(ENVELOPE), '138****5678');
});

test('Vue 2 安装注册全局过滤器', () => {
  const filters = {};
  const Vue = { filter: (name, fn) => { filters[name] = fn; } };

  installVue2(Vue);

  assert.equal(typeof filters.mask, 'function');
  assert.equal(filters.mask(ENVELOPE), '138****5678');
});

test('Vue 2 安装拒绝 Vue 3 的实例', () => {
  // 传 Vue 3 的 createApp 结果会得到明确错误，而不是静默失效
  assert.throws(() => installVue2({}), /需要 Vue 2/);
});

test('组合式函数返回同一个 mask', () => {
  const { mask: m } = useVueSensitive();

  assert.equal(m, mask);
  assert.equal(m(ENVELOPE), '138****5678');
});

test('WXS 模块：逻辑与 core 一致', () => {
  const source = readFileSync(join(HERE, '../src/adapters/sensitive.wxs'), 'utf8');

  // WXS 是微信自有的脚本语言，但语法是 CommonJS 的子集，
  // 用 vm 在沙箱里跑一遍能验证逻辑正确
  const sandbox = { module: { exports: {} } };
  vm.createContext(sandbox);
  vm.runInContext(source, sandbox);

  const wxs = sandbox.module.exports;

  assert.equal(wxs.mask(ENVELOPE), '138****5678');
  assert.equal(wxs.mask('13812345678'), '13812345678');
  assert.equal(wxs.mask(null), null);
  assert.equal(wxs.mask(42), 42);

  assert.equal(wxs.isEnvelope(ENVELOPE), true);
  assert.equal(wxs.isEnvelope('_st:abc'), false);
  assert.equal(wxs.isEnvelope('_mask|too|few'), false);
});

test('WXS 模块：与 core 的 mask 行为相同', () => {
  const source = readFileSync(join(HERE, '../src/adapters/sensitive.wxs'), 'utf8');
  const sandbox = { module: { exports: {} } };
  vm.createContext(sandbox);
  vm.runInContext(source, sandbox);

  const wxs = sandbox.module.exports;

  const samples = [
    ENVELOPE,
    '_mask|GM|a|b|c|1101**********1234',
    '_mask|MODERN|a|b|c|',
    '13812345678',
    '',
    '_st:abc'
  ];

  for (const sample of samples)
    assert.equal(wxs.mask(sample), mask(sample), '不一致: ' + sample);

  for (const sample of [ENVELOPE, '13812345678', ''])
    assert.equal(wxs.isEnvelope(sample), isEnvelope(sample), '不一致: ' + sample);
});
