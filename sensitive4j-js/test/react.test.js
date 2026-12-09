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

/**
 * React 适配的测试。
 *
 * <p>{@code react} 是可选 peer dependency——本包不装它。所以这里只验证
 * <b>隔离性</b>：引入核心入口和 Vue 适配不会连带拉进 React。
 *
 * <p>React 适配本身的逻辑是三个 API 调用（{@code createElement} /
 * {@code useCallback} / {@code useMemo}），真正的验证要在装了 React 的项目里做。
 * 一个没装 React 的库里测它，只能测出桩代码的行为，没有价值。
 */

test('核心入口不依赖任何框架', async () => {
  const core = await import('../src/index.js');

  assert.equal(typeof core.mask, 'function');
  assert.equal(typeof core.maskDeep, 'function');
});

test('Vue 适配不引入 React', async () => {
  const vue = await import('../src/adapters/vue.js');

  assert.equal(typeof vue.SensitivePlugin.install, 'function');
  // 模块图里不该出现 react
  assert.equal(vue.useSensitive().mask('_mask|MODERN|a|b|c|138****5678'), '138****5678');
});

test('没装 react 时导入 react 适配失败，不影响核心', async () => {
  // 这正是可选 peerDependency 的预期行为：
  // 只有真的要用 React 适配的项目才需要装 react
  await assert.rejects(
    () => import('../src/adapters/react.js'),
    /Cannot find package 'react'/,
    '没装 react 时应该导入失败'
  );

  // 核心照常可用
  const core = await import('../src/index.js');
  assert.equal(core.mask('_mask|MODERN|a|b|c|138****5678'), '138****5678');
});
