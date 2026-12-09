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
 * React 适配。
 *
 * <pre>{@code
 * import { SensitiveText, useSensitive } from '@asialjim/sensitive4j/react';
 *
 * // 组件方式
 * <SensitiveText value={user.mobile} />
 *
 * // Hook 方式
 * const { mask, maskDeep } = useSensitive();
 * }</pre>
 *
 * <p><b>react 是 peer dependency</b>——不给 Vue 项目强塞 React。
 *
 * <h2>为什么 Hook 里包一层 useCallback</h2>
 *
 * <p>{@code mask} 本身是模块级函数，引用天然稳定。包一层是为了让
 * {@code useSensitive()} 的返回对象也稳定，避免每次渲染都产生新对象
 * 触发下游 {@code useEffect} 的依赖比较。
 */

import {createElement, useCallback, useMemo} from 'react';

import {mask, maskDeep} from '../core.js';

/**
 * Hook。
 *
 * @returns {{mask: function(*): *, maskDeep: function(*): *}}
 */
export function useSensitive() {
  const stableMask = useCallback(value => mask(value), []);
  const stableMaskDeep = useCallback(data => maskDeep(data), []);

  return useMemo(
    () => ({ mask: stableMask, maskDeep: stableMaskDeep }),
    [stableMask, stableMaskDeep]
  );
}

/**
 * 展示敏感字段的组件。
 *
 * <p>纯展示——{@code value} 是从接口拿到的原始信封，组件内部取掩码。
 * <b>表单提交不要用它</b>，那需要原始信封。
 *
 * @param {object} props
 * @param {*}      props.value     原始值，可能是信封
 * @param {string} props.as       渲染成什么标签，默认 {@code span}
 * @param {object} props.children  忽略；用 {@code value} 传值
 * @returns {object} React 元素
 */
export function SensitiveText({ value, as = 'span', ...rest }) {
  const text = useMemo(() => mask(value), [value]);

  return createElement(as, rest, text);
}
