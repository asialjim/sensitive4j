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
package com.asialjim.sensitive4j.encrypt;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * 策略工厂。
 *
 * <p>按模式取策略，GM 不可用时抛明确的错误而不是返回 {@code null}——
 * "选了国密但没引 BouncyCastle"是配置问题，应该在启动期暴露。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public final class EncryptionStrategyFactory {

    private static final Map<AlgorithmMode, EncryptionStrategy> STRATEGIES = new EnumMap<>(AlgorithmMode.class);

    static {
        STRATEGIES.put(AlgorithmMode.MODERN, new ModernEncryptionStrategy());
        STRATEGIES.put(AlgorithmMode.GM, new GmEncryptionStrategy());
    }

    private EncryptionStrategyFactory() {
    }

    /**
     * 取策略。
     *
     * @param mode 模式
     * @return 策略
     * @throws IllegalArgumentException 模式未知
     * @throws IllegalStateException    该模式在当前环境不可用
     */
    public static EncryptionStrategy of(AlgorithmMode mode) {
        Objects.requireNonNull(mode, "mode 不能为空");

        EncryptionStrategy strategy = STRATEGIES.get(mode);
        if (Objects.isNull(strategy))
            throw new IllegalArgumentException("没有算法模式 " + mode + " 的实现");

        if (!strategy.available())
            throw new IllegalStateException(
                    "算法模式 " + mode + " 在当前环境不可用——"
                            + (mode == AlgorithmMode.GM
                            ? "请引入 org.bouncycastle:bcprov-jdk18on"
                            : "请检查 JDK 版本"));

        return strategy;
    }
}
