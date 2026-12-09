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
 * 英文姓名。
 *
 * <p>默认行为：保留首尾各 1 字符。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public class EnglishNameSensitiveHandler extends SensitiveHandler {

    @Override
    public SensitiveType type() {
        return SensitiveType.EnglishName;
    }
}
