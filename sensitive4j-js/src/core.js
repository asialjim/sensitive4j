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
 * sensitive4j 的浏览器端工具。
 *
 * <h2>它做什么</h2>
 *
 * <p>后端把敏感字段以 {@code _mask} 信封的形式返回：
 *
 * <pre>
 * _mask|MODERN|nonce|cipher|mac|138****5678
 * </pre>
 *
 * <p>前四段是密文，最后一段是掩码。前端<b>只读最后一段</b>用于展示，
 * 提交时<b>原样回传整个信封</b>——后端拿到信封能还原出原文，用户没改过的字段
 * 因此不会丢。
 *
 * <h2>它不做什么</h2>
 *
 * <p><b>不解密。</b>前端没有密钥，也不该有。解密由后端或日志检索方完成。
 *
 * <p>所以这里没有任何加密算法——只有字符串切分。
 */

/**
 * 信封前缀。
 */
const PREFIX = '_mask|';

/**
 * 信封的段数。
 *
 * <p>{@code _mask | mode | nonce | cipher | mac | mask}
 */
const SEGMENTS = 6;

/**
 * 从信封里提取展示用的掩码。
 *
 * <p>不是信封的值原样返回——这样 {@code mask()} 可以直接套在任何字段上，
 * 不用先判断类型。
 *
 * @param {*} value 可能是信封的值
 * @returns {*} 掩码，或原值
 */
export function mask(value) {
  if (typeof value !== 'string')
    return value;

  const parts = value.split('|');

  // 段数不对说明不是有效信封，原样返回而不是猜
  if (parts.length !== SEGMENTS || parts[0] !== '_mask')
    return value;

  return parts[5];
}

/**
 * 是否是信封。
 *
 * @param {*} value 待判断的值
 * @returns {boolean} 是信封返回 {@code true}
 */
export function isEnvelope(value) {
  if (typeof value !== 'string' || !value.startsWith(PREFIX))
    return false;

  return value.split('|').length === SEGMENTS;
}

/**
 * 递归把对象里的信封替换成掩码。
 *
 * <h2>只用于纯展示</h2>
 *
 * <p>处理后的对象<b>不能再回传给后端</b>——信封已经被掩码替代，
 * 后端拿到 {@code 138****5678} 只会把它当成"用户没改"，进而保持原值。
 * 也就是说，任何通过 {@code maskDeep} 处理过的数据提交回去都<b>不会更新</b>敏感字段。
 *
 * <p>只在纯展示场景（列表、详情页）用它。表单提交必须用原始对象。
 *
 * @param {*} data        待处理的数据，可以是对象、数组或标量
 * @param {number} depth  剩余递归深度，防止循环引用
 * @returns {*} 处理后的副本，原对象不变
 */
export function maskDeep(data, depth = 8) {
  if (depth <= 0)
    return data;

  if (typeof data === 'string')
    return mask(data);

  if (Array.isArray(data))
    return data.map(item => maskDeep(item, depth - 1));

  if (data === null || typeof data !== 'object')
    return data;

  const result = {};

  for (const [key, value] of Object.entries(data))
    result[key] = maskDeep(value, depth - 1);

  return result;
}

/**
 * 统计一个对象里有多少个信封字段。
 *
 * <p>用于开发期自检：接口返回里应该只有标注了 {@code @Sensitive} 的字段是信封，
 * 数量对不上说明后端漏配了注解，或者多了不该有的。
 *
 * @param {*} data 待检查的数据
 * @returns {number} 信封数量
 */
export function countEnvelopes(data) {
  if (typeof data === 'string')
    return isEnvelope(data) ? 1 : 0;

  if (Array.isArray(data))
    return data.reduce((sum, item) => sum + countEnvelopes(item), 0);

  if (data === null || typeof data !== 'object')
    return 0;

  return Object.values(data).reduce((sum, value) => sum + countEnvelopes(value), 0);
}
