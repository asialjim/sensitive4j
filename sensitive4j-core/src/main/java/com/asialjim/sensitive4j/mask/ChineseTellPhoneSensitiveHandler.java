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
package com.asialjim.sensitive4j.mask;

/**
 * 固定电话。
 *
 * <p>默认行为：保留前 3 后 4。区号与分机号的连字符也会被星号覆盖，这是有意的——
 * 脱敏结果只要能被人类核对，不需要保持格式。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public class ChineseTellPhoneSensitiveHandler extends SensitiveHandler {

    @Override
    public SensitiveType type() {
        return SensitiveType.ChineseTellPhone;
    }
}
