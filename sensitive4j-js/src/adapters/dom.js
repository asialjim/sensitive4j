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
 * 原生 DOM 的字段绑定。
 *
 * <h2>它解决什么</h2>
 *
 * <p>没有框架双向绑定时，"输入框显示掩码、提交时还原本信封"这件事要手写：
 *
 * <pre>{@code
 * input.value = mask(user.mobile);
 * // 提交时
 * if (input.value !== mask(user.mobile)) payload.mobile = input.value;
 * }</pre>
 *
 * <p>每个敏感字段都要写一遍，而且 {@code mask(...)} 被调了两次——
 * 一旦有人把初始值改成别的（比如空串），判断就失效了。
 *
 * <p>{@link maskedField} 把它收成一个对象：初始值只算一次，改没改由它自己记。
 *
 * <h2>它不做什么</h2>
 *
 * <p>不是响应式框架，不监听 {@code input} 事件，不重新渲染。只在
 * {@link MaskedField#value()} 被调用时比较当前值与初始值。
 * 一个字段一次比较，没有性能负担。
 */

import {mask} from '../core.js';

/**
 * 绑定一个敏感字段到 input。
 *
 * <pre>{@code
 * const mobile = maskedField(document.querySelector('#mobile'), user.mobile);
 *
 * // 提交
 * const payload = { ...user, mobile: mobile.value() };
 * }</pre>
 *
 * <p>用户没改过 {@code value()} 返回<b>原始信封</b>（后端能还原）；
 * 改过则返回用户输入的新值（后端按新值处理）。
 *
 * @param {HTMLInputElement|HTMLTextAreaElement} input    输入框
 * @param {*}                                    envelope 后端返回的原始值，可能是信封
 * @returns {MaskedField}
 */
export function maskedField(input, envelope) {
  if (!input || typeof input !== 'object')
    throw new TypeError('maskedField 的第一个参数必须是 input 元素');

  // 初始值只算一次。后面所有判断都用它，不受外部改动影响
  const initial = mask(envelope);
  const original = envelope;

  // input 的 value 只接受字符串，null / undefined 要显示成空串
  const isEmptyDisplay = initial === null || initial === undefined;

  input.value = isEmptyDisplay ? '' : initial;

  return {
    /**
     * 提交用的值。
     *
     * @returns {*} 没改过是原始信封，改过是当前输入值
     */
    value() {
      // null / undefined 被显示成空串了。用户没输入内容就还原成原值，
      // 否则提交上去的会是空串而不是 null——两者的语义完全不同
      if (isEmptyDisplay && input.value === '')
        return original;

      return input.value === initial ? original : input.value;
    },

    /**
     * 用户是否改过。
     *
     * @returns {boolean}
     */
    get dirty() {
      return isEmptyDisplay ? input.value !== '' : input.value !== initial;
    },

    /**
     * 复位到初始状态。
     */
    reset() {
      input.value = isEmptyDisplay ? '' : initial;
    }
  };
}

/**
 * 批量绑定。
 *
 * <pre>{@code
 * const fields = maskedFields(document.querySelector('form'), user);
 *
 * // 提交
 * const payload = { ...user };
 * for (const [name, field] of Object.entries(fields))
 *   payload[name] = field.value();
 * }</pre>
 *
 * <p>扫描容器内所有带 {@code data-sensitive} 属性的输入框，属性值就是字段名：
 *
 * <pre>{@code
 * <input data-sensitive="mobile" />
 * <input data-sensitive="idCard" />
 * }</pre>
 *
 * @param {HTMLElement} container 容器，通常是 form
 * @param {object}      source    后端返回的原始对象
 * @returns {Object<string, MaskedField>} 字段名 → 绑定
 */
export function maskedFields(container, source) {
  if (!container || typeof container.querySelectorAll !== 'function')
    throw new TypeError('maskedFields 的第一个参数必须是 DOM 容器');

  const fields = {};

  for (const input of container.querySelectorAll('[data-sensitive]')) {
    const name = input.dataset.sensitive;

    if (!name)
      continue;

    fields[name] = maskedField(input, source?.[name]);
  }

  return fields;
}

/**
 * 从绑定里取出可提交的对象。
 *
 * <pre>{@code
 * const payload = maskedPayload(user, fields);
 * }</pre>
 *
 * @param {object}                      source 后端返回的原始对象
 * @param {Object<string, MaskedField>} fields {@link maskedFields} 的结果
 * @returns {object} 可提交的对象
 */
export function maskedPayload(source, fields) {
  const payload = { ...source };

  for (const [name, field] of Object.entries(fields))
    payload[name] = field.value();

  return payload;
}
