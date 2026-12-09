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
 * 核心入口。
 *
 * <p>框架适配在 {@code @asialjim/sensitive4j/vue} 与
 * {@code @asialjim/sensitive4j/react} 子路径下，不在这里导出——
 * 装了 React 的项目不该因为引入这个包就拉进 Vue 的适配代码。
 */

export { mask, isEnvelope, maskDeep, countEnvelopes } from './core.js';
export { maskedField, maskedFields, maskedPayload } from './adapters/dom.js';
export { bindTemplates } from './adapters/template.js';
