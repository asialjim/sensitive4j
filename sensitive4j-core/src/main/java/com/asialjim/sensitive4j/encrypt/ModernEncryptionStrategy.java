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

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.IvParameterSpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Objects;

/**
 * ChaCha20-Poly1305 认证加密。
 *
 * <h2>为什么默认推荐它</h2>
 *
 * <ul>
 *   <li><b>JDK 自带</b>——JDK 11 起 {@code ChaCha20-Poly1305} 是标准算法，
 *       不需要 BouncyCastle</li>
 *   <li><b>AEAD</b>——加密与完整性一次完成，密文被改一个字节解密就会失败</li>
 *   <li><b>只需一把密钥</b>——没有独立的 MAC 密钥要管</li>
 * </ul>
 *
 * <h2>nonce 的处理</h2>
 *
 * <p>12 字节随机数，每次加密重新生成，随密文一起存进信封。
 * <b>绝不复用 nonce</b>——同一密钥下重复的 nonce 会让 ChaCha20 的密钥流重复，
 * 攻击者异或两个密文就能消掉密钥流。
 *
 * <p>随机会不会撞？12 字节 96 bit，按生日界算要加密约 2^48 次才有 50% 碰撞概率。
 * 单个字段的加密次数远到不了这个量级。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public class ModernEncryptionStrategy implements EncryptionStrategy {

    /**
     * JCA 算法名。
     */
    private static final String TRANSFORMATION = "ChaCha20-Poly1305";

    /**
     * nonce 长度，ChaCha20-Poly1305 规定为 12 字节。
     */
    private static final int NONCE_LENGTH = 12;

    /**
     * 认证标签长度，Poly1305 固定 16 字节。
     */
    private static final int TAG_LENGTH = 16;

    private static final SecureRandom RANDOM = new SecureRandom();

    @Override
    public EncryptionResult encrypt(String plaintext, SecretKey encKey, SecretKey macKey) throws GeneralSecurityException {

        Objects.requireNonNull(plaintext, "plaintext 不能为空");
        Objects.requireNonNull(encKey, "encKey 不能为空");

        byte[] nonce = new byte[NONCE_LENGTH];
        RANDOM.nextBytes(nonce);

        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.ENCRYPT_MODE, encKey, new IvParameterSpec(nonce));

        // doFinal 的输出末尾自带 16 字节认证标签
        byte[] output = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));

        byte[] cipherText = new byte[output.length - TAG_LENGTH];
        byte[] tag = new byte[TAG_LENGTH];
        System.arraycopy(output, 0, cipherText, 0, cipherText.length);
        System.arraycopy(output, cipherText.length, tag, 0, TAG_LENGTH);

        return new EncryptionResult(AlgorithmMode.MODERN, nonce, cipherText, tag);
    }

    @Override
    public String decrypt(EncryptionResult encrypted, SecretKey encKey, SecretKey macKey) throws GeneralSecurityException {

        Objects.requireNonNull(encrypted, "encrypted 不能为空");
        Objects.requireNonNull(encKey, "encKey 不能为空");

        // 把密文和标签拼回去——JDK 的 AEAD 接口按"密文||标签"的形式接收
        byte[] cipherText = encrypted.encrypt() == null ? new byte[0] : encrypted.encrypt();
        byte[] tag = encrypted.mac() == null ? new byte[0] : encrypted.mac();

        byte[] input = new byte[cipherText.length + tag.length];
        System.arraycopy(cipherText, 0, input, 0, cipherText.length);
        System.arraycopy(tag, 0, input, cipherText.length, tag.length);

        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.DECRYPT_MODE, encKey, new IvParameterSpec(encrypted.nonce()));

        return new String(cipher.doFinal(input), StandardCharsets.UTF_8);
    }

    @Override
    public AlgorithmMode algorithmMode() {
        return AlgorithmMode.MODERN;
    }
}
