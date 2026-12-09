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

import javax.crypto.SecretKey;
import java.security.GeneralSecurityException;

/**
 * 密钥仓储。
 *
 * <p>web4j 不提供实现——密钥从哪来（配置文件、KMS、Vault、HSM）是部署决定。
 *
 * <p>实现方需要保证同一模式的密钥在应用生命周期内稳定：换密钥会让历史数据读不出来，
 * 那是有计划的迁移，不是运行时能自动处理的事。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public interface SecretKeyRepository {

    /**
     * 取指定模式的密钥。
     *
     * @param mode 算法模式
     * @return 密钥对
     * @throws GeneralSecurityException 密钥不可用
     */
    KeyTriple keysOf(AlgorithmMode mode) throws GeneralSecurityException;

    /**
     * 一对密钥。
     *
     * <p>{@code macKey} 在 MODERN 模式下为 {@code null}——AEAD 的认证标签由
     * {@code Cipher} 一并产出。
     *
     * @param encKey 加密密钥
     * @param macKey MAC 密钥
     */
    record KeyTriple(SecretKey encKey, SecretKey macKey) {
    }
}
