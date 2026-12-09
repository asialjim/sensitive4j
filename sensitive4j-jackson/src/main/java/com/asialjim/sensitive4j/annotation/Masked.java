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
package com.asialjim.sensitive4j.annotation;

/**
 * 反序列化遇到掩码值时的处理策略。
 *
 * <h2>为什么需要这个</h2>
 *
 * <p>前端拿到的敏感字段是掩码形式（{@code 138****5678}）。用户改了别的字段后
 * 整体提交回来，掩码值也跟着回来了。
 *
 * <p>如果直接把 {@code 138****5678} 当成新值写库，真实号码就永久丢了。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public enum Masked {

    /**
     * 置为 {@code null}。
     *
     * <p><b>默认策略。</b>配合 ORM 的"null 不更新"行为，未修改的字段自然保持原值——
     * 前端不需要做任何额外处理，后端也不需要判断"这个字段改没改"。
     *
     * <p>代价是前端无法通过这个接口把字段改成真正的掩码字符串。但
     * {@code 138****5678} 本来就不是合法手机号，{@code match=true} 的校验会先拒掉。
     */
    NULL,

    /**
     * 抛 {@link IllegalArgumentException}。
     *
     * <p>适合"提交表单里不该出现掩码值"的场景——比如创建接口，前端拿到的一定是
     * 空值或真实值，出现掩码说明调用方搞错了。
     */
    REJECT,

    /**
     * 原样保留掩码字符串。
     *
     * <p><b>只用于纯展示、不回库的 DTO。</b>字段会变成 {@code 138****5678} 这种
     * 非真实值，拿去写库会把数据毁掉。
     */
    KEEP
}
