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
 * 电子邮箱。
 *
 * <p><b>域名完整保留</b>：{@code zhangsan@example.com} → {@code zha***@example.com}。
 * 域名不是敏感信息，遮掉反而让人认不出自己的邮箱；本地部分保留前 3 位已经足够识别。
 *
 * <p>本地部分短于 4 位时只留首字符——{@code ab@x.com} → {@code a*@x.com}，
 * 而不是把两个字符都保住等于没遮。
 *
 * <p>格式不合法（没有 @）时退回整体脱敏：这种情况本该被正则校验拦住，
 * 走到这里是 {@code match=false} 的调用方，给它一个安全的兜底。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public class EMailSensitiveHandler extends SensitiveHandler {

    @Override
    public SensitiveType type() {
        return SensitiveType.EMail;
    }
    @Override
    public Function<String, String> function() {
        return source -> {
            int at = source.lastIndexOf('@');

            if (at <= 0)
                return maskMiddle(source, type().prefix(), type().suffix());

            String local = source.substring(0, at);
            String domain = source.substring(at);

            // 本地部分：长于 3 位留前 3，否则只留首字符
            int keep = local.length() > 3 ? 3 : 1;

            return local.substring(0, keep) + repeat(local.length() - keep) + domain;
        };
    }
}
