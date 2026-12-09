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
 * 加密策略。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public interface EncryptionStrategy {

    /**
     * 加密。
     *
     * @param plaintext 明文
     * @param encKey    加密密钥
     * @param macKey    MAC 密钥；不需要时为 {@code null}
     * @return 密文信封
     * @throws GeneralSecurityException 加密失败
     */
    EncryptionResult encrypt(String plaintext, SecretKey encKey, SecretKey macKey)
            throws GeneralSecurityException;

    /**
     * 解密。
     *
     * @param encrypted 密文信封
     * @param encKey    加密密钥
     * @param macKey    MAC 密钥；不需要时为 {@code null}
     * @return 明文
     * @throws GeneralSecurityException 解密失败或完整性校验不通过
     */
    String decrypt(EncryptionResult encrypted, SecretKey encKey, SecretKey macKey)
            throws GeneralSecurityException;

    /**
     * 本策略对应的算法模式。
     *
     * @return 模式
     */
    AlgorithmMode algorithmMode();

    /**
     * 运行环境是否支持本策略。
     *
     * <p>GM 依赖 BouncyCastle，没引这个库时返回 {@code false}。
     *
     * @return 支持返回 {@code true}
     */
    default boolean available() {
        return true;
    }
}
