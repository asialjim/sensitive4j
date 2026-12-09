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

/**
 * HTML 模板绑定。
 *
 * <h2>它解决什么</h2>
 *
 * <p>没有 Vue / React 时，把掩码渲染到页面上要手写 DOM 操作：
 *
 * <pre>{@code
 * document.querySelector('#mobile').textContent = mask(user.mobile);
 * }</pre>
 *
 * <p>字段一多就是一堆重复。这里提供模板语法：
 *
 * <pre>{@code
 * <p>{{ user.mobile | mask }}</p>
 * <p>{{ mask(user.mobile) }}</p>
 * }</pre>
 *
 * <pre>{@code
 * bindTemplates(document.querySelector('#app'), { user });
 * }</pre>
 *
 * <h2>为什么不用 eval</h2>
 *
 * <p>参考实现用 {@code new Function} 求值整个表达式。那等于把模板当代码执行——
 * 模板来自后端或用户输入时，XSS 的入口就打开了。
 *
 * <p>这里只认三种形式，全部用正则解析，不碰 {@code eval}：
 *
 * <ul>
 *   <li>{@code path.to.value} —— 按点号取属性</li>
 *   <li>{@code path | filter1 | filter2} —— 过滤器链</li>
 *   <li>{@code filter(path)} —— 单参数函数调用</li>
 * </ul>
 *
 * <p>复杂表达式请直接在页面 JS 里算好再放进作用域。
 *
 * <h2>性能</h2>
 *
 * <p>只遍历<b>文本节点</b>（{@code TreeWalker} + {@code SHOW_TEXT}），不遍历所有元素。
 * 参考实现的 {@code querySelectorAll('*')} 在中等规模的页面上要遍历几千个节点。
 *
 * <p>扫描是一次性的。动态插入的内容不会自动处理——需要的话绑定后手动再调一次，
 * 或者用你自己的渲染逻辑。
 */

import {mask} from '../core.js';

/**
 * 模板语法。
 */
const TEMPLATE = /\{\{([^{}]+)\}\}/g;

/**
 * 函数调用形式：{@code filter(path)} 或 {@code filter()}。
 */
const CALL = /^([A-Za-z_$][\w$]*)\s*\(\s*([^)]*?)\s*\)$/;

/**
 * 内置过滤器。
 */
const BUILT_IN = { mask };

/**
 * 绑定模板。
 *
 * <pre>{@code
 * const scope = { user };
 * bindTemplates(document.querySelector('#app'), scope);
 * }</pre>
 *
 * <pre>{@code
 * <div id="app">
 *   <p>{{ user.mobile | mask }}</p>
 *   <p>{{ mask(user.mobile) }}</p>
 *   <p>{{ user.nickname }}</p>
 * </div>
 * }</pre>
 *
 * @param {HTMLElement} container 作用范围，不要传 document——那会扫整个页面
 * @param {object}      scope     数据作用域
 * @param {object}      options   可选配置
 * @param {object}      options.filters 额外的过滤器
 * @returns {number} 处理的文本节点数
 */
export function bindTemplates(container, scope = {}, options = {}) {
  if (!container || typeof container.ownerDocument !== 'object')
    throw new TypeError('bindTemplates 的第一个参数必须是 DOM 元素');

  const filters = { ...BUILT_IN, ...(options.filters || {}) };
  const doc = container.ownerDocument;

  const walker = doc.createTreeWalker(container, NodeFilter.SHOW_TEXT);

  // 先收集再替换：边遍历边改 nodeValue 会让 TreeWalker 行为不确定
  const nodes = [];
  while (walker.nextNode()) {
    if (walker.currentNode.nodeValue.includes('{{'))
      nodes.push(walker.currentNode);
  }

  for (const node of nodes) {
    node.nodeValue = node.nodeValue.replace(
      TEMPLATE,
      (_, expr) => render(expr.trim(), scope, filters)
    );
  }

  return nodes.length;
}

/**
 * 求值一个表达式。
 *
 * @param {string} expr    表达式
 * @param {object} scope   作用域
 * @param {object} filters 过滤器
 * @returns {string} 渲染结果
 */
function render(expr, scope, filters) {
  if (!expr)
    return '';

  // 过滤器链：user.mobile | mask | upper
  if (expr.includes('|')) {
    const parts = expr.split('|').map(part => part.trim());
    let value = resolve(parts[0], scope);

    for (let i = 1; i < parts.length; i++) {
      const fn = filters[parts[i]];

      if (typeof fn !== 'function') {
        console.warn('[sensitive4j] 未知的过滤器:', parts[i]);
        continue;
      }

      value = fn(value);
    }

    return stringify(value);
  }

  // 函数调用：mask(user.mobile)
  const call = expr.match(CALL);
  if (call) {
    const fn = filters[call[1]];

    if (typeof fn !== 'function') {
      console.warn('[sensitive4j] 未知的函数:', call[1]);
      return '';
    }

    return stringify(fn(resolve(call[2], scope)));
  }

  // 纯路径：user.mobile
  return stringify(resolve(expr, scope));
}

/**
 * 按点号取属性。
 *
 * @param {string} path  属性路径
 * @param {object} scope 作用域
 * @returns {*} 值
 */
function resolve(path, scope) {
  if (!path)
    return scope;

  let value = scope;

  for (const key of path.split('.')) {
    if (value === null || value === undefined)
      return undefined;

    value = value[key];
  }

  return value;
}

/**
 * 转成可插入文本的值。
 *
 * @param {*} value 值
 * @returns {string}
 */
function stringify(value) {
  if (value === null || value === undefined)
    return '';

  return String(value);
}
