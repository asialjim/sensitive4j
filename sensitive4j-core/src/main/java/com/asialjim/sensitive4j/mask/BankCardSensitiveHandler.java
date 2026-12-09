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

import java.util.function.Function;

/**
 * 银行卡号。
 *
 * <p>默认的"前 6 后 4"对 16 位卡是 {@code 622202******1234}，中间 6 个星号。
 * 这里改成<b>按发卡行分组</b>的形式：{@code 622202********1234}——星号数量与
 * 被遮掉的位数一致，一眼能看出这是 16 位还是 19 位的卡。
 *
 * <p>长度不足 11 位（前 6 + 后 4 再加至少 1 位）时退回默认行为，避免出现
 * 前后重叠的怪异结果。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public class BankCardSensitiveHandler extends SensitiveHandler {

    @Override
    public SensitiveType type() {
        return SensitiveType.BankCard;
    }
    @Override
    public Function<String, String> function() {
        return source -> {
            if (source.length() < 11)
                return maskMiddle(source, 6, 4);

            return source.substring(0, 6)
                    + repeat(source.length() - 10)
                    + source.substring(source.length() - 4);
        };
    }
}
