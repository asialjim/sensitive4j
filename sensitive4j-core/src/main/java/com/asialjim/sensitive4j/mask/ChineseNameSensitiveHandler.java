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
 * 中文姓名。
 *
 * <p>默认的"首尾各 1 字"对三字及以上姓名没问题（{@code 张三丰} → {@code 张*丰}），
 * 但对两字姓名会退化成 {@code **}——两个字全被遮掉，等于没有展示。
 *
 * <p>所以两字姓名特判为<b>只留首字</b>：{@code 张三} → {@code 张*}。
 * 含间隔号的少数民族姓名按"·"分段，每段独立处理。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public class ChineseNameSensitiveHandler extends SensitiveHandler {

    @Override
    public SensitiveType type() {
        return SensitiveType.ChineseName;
    }
    @Override
    public Function<String, String> function() {
        return source -> {
            if (!source.contains("·"))
                return maskOne(source);

            // 少数民族姓名：每段独立脱敏，保留间隔号
            String[] parts = source.split("·", -1);
            StringBuilder sb = new StringBuilder(source.length());

            for (int i = 0; i < parts.length; i++) {
                if (i > 0)
                    sb.append('·');
                sb.append(maskOne(parts[i]));
            }

            return sb.toString();
        };
    }

    /**
     * 单个姓名段脱敏。
     *
     * @param name 姓名或姓名的一段
     * @return 脱敏结果
     */
    private static String maskOne(String name) {
        if (name.length() <= 1)
            return name;

        // 两字只留首字，三字及以上留首尾
        if (name.length() == 2)
            return name.charAt(0) + repeat(1);

        return name.charAt(0) + repeat(name.length() - 2) + name.charAt(name.length() - 1);
    }
}
