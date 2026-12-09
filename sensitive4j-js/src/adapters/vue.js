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
 * Vue 适配。
 *
 * <h2>Vue 3（推荐）</h2>
 *
 * <pre>{@code
 * import { createApp } from 'vue';
 * import { SensitivePlugin } from '@asialjim/sensitive4j/vue';
 *
 * createApp(App).use(SensitivePlugin).mount('#app');
 * }</pre>
 *
 * <p>模板里直接 {@code {{ $mask(user.mobile) }}}。
 *
 * <h2>Vue 2</h2>
 *
 * <pre>{@code
 * import { installVue2 } from '@asialjim/sensitive4j/vue';
 *
 * installVue2(Vue);        // 注册全局过滤器 mask
 * }</pre>
 *
 * <p>模板里 {@code {{ user.mobile | mask }}}。
 *
 * <h2>为什么不自动探测 Vue 版本</h2>
 *
 * <p>Vue 2 的 {@code Vue.filter} 和 Vue 3 的 {@code app.config.globalProperties}
 * 是两套 API，自动探测要么靠猜 {@code Vue.version} 字符串，要么等到运行时才发现用错了。
 * 显式调用对应的方法，错误在启动时就暴露。
 */

import {mask} from '../core.js';

/**
 * 组合式函数。
 *
 * <p>Vue 3 的 {@code <script setup>} 里也能直接用。
 *
 * @returns {{mask: function(*): *, isEnvelope: function(*): boolean}}
 */
export function useSensitive() {
  return { mask };
}

/**
 * Vue 3 插件。
 *
 * <p>注册后模板里可以用 {@code $mask}。
 */
export const SensitivePlugin = {
  /**
   * 插件安装方法。
   *
   * @param {object} app Vue 3 应用实例
   */
  install(app) {
    app.config.globalProperties.$mask = mask;
  }
};

/**
 * Vue 2 安装函数。
 *
 * @param {object} Vue Vue 2 构造函数
 */
export function installVue2(Vue) {
  if (!Vue || typeof Vue.filter !== 'function') {
    throw new Error('installVue2 需要 Vue 2 的构造函数，Vue 3 请用 SensitivePlugin');
  }

  Vue.filter('mask', mask);
}
