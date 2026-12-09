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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.IvParameterSpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.Provider;
import java.security.SecureRandom;
import java.security.Security;
import java.util.Objects;

/**
 * 国密：SM4/CBC 加密 + HmacSM3 消息认证。
 *
 * <h2>为什么不是 SM4-GCM</h2>
 *
 * <p>国密标准里的 AEAD 组合并不普及，BouncyCastle 的 {@code SM4/GCM} 在不同版本上
 * 支持程度不一致。CBC + HMAC 是更稳妥的组合，代价是要管两把密钥。
 *
 * <h2>为什么 MAC 覆盖的是密文而不是明文</h2>
 *
 * <p>Encrypt-then-MAC：先加密，再对密文算 MAC。这样解密方<b>先验 MAC 再解密</b>，
 * 密文被篡改时直接拒绝，不会把畸形数据喂给解密器——能挡掉一大类填充预言攻击。
 *
 * <h2>BouncyCastle 是可选的</h2>
 *
 * <p>{@code bcprov-jdk18on} 在本模块是 {@code optional} 依赖。没引入时
 * {@link #available()} 返回 {@code false}，选择 GM 模式会得到明确的启动错误，
 * 而不是运行到第一次加密才炸。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public class GmEncryptionStrategy implements EncryptionStrategy {

    private static final Logger log = LoggerFactory.getLogger(GmEncryptionStrategy.class);

    /**
     * 算法名。
     */
    private static final String CIPHER = "SM4/CBC/PKCS5Padding";

    /**
     * MAC 算法名。
     */
    private static final String MAC = "HmacSM3";

    /**
     * BouncyCastle 的 Provider 名。
     */
    private static final String PROVIDER = "BC";

    /**
     * IV 长度，SM4 分组为 128 bit。
     */
    private static final int IV_LENGTH = 16;

    private static final SecureRandom RANDOM = new SecureRandom();

    /**
     * 是否可用。
     *
     * <p>静态求值一次：{@link Security#addProvider} 是幂等的，但 {@code getProvider}
     * 每次调用都要遍历 Provider 列表。加锁保证并发首次调用只注册一次。
     *
     * @return 可用返回 {@code true}
     */
    public static boolean isAvailable() {
        return ProviderHolder.AVAILABLE;
    }

    /**
     * @return BouncyCastle 的 Provider；不可用时返回 {@code null}
     */
    private static Provider provider() {
        return Security.getProvider(PROVIDER);
    }

    @Override
    public EncryptionResult encrypt(String plaintext, SecretKey encKey, SecretKey macKey) throws GeneralSecurityException {

        Objects.requireNonNull(plaintext, "plaintext 不能为空");
        Objects.requireNonNull(encKey, "encKey 不能为空");
        Objects.requireNonNull(macKey, "GM 模式必须提供 macKey");

        ensureAvailable();

        byte[] iv = new byte[IV_LENGTH];
        RANDOM.nextBytes(iv);

        Cipher cipher = Cipher.getInstance(CIPHER, PROVIDER);
        cipher.init(Cipher.ENCRYPT_MODE, encKey, new IvParameterSpec(iv));
        byte[] cipherText = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));

        Mac mac = Mac.getInstance(MAC, PROVIDER);
        mac.init(macKey);
        byte[] tag = mac.doFinal(cipherText);

        return new EncryptionResult(AlgorithmMode.GM, iv, cipherText, tag);
    }

    @Override
    public String decrypt(EncryptionResult encrypted, SecretKey encKey, SecretKey macKey) throws GeneralSecurityException {

        Objects.requireNonNull(encrypted, "encrypted 不能为空");
        Objects.requireNonNull(encKey, "encKey 不能为空");
        Objects.requireNonNull(macKey, "GM 模式必须提供 macKey");

        ensureAvailable();

        byte[] cipherText = encrypted.encrypt() == null ? new byte[0] : encrypted.encrypt();

        // 先验 MAC 再解密：密文被篡改时直接拒绝，不把畸形数据喂给解密器
        Mac mac = Mac.getInstance(MAC, PROVIDER);
        mac.init(macKey);
        byte[] expected = mac.doFinal(cipherText);

        if (!constantTimeEquals(expected, encrypted.mac()))
            throw new GeneralSecurityException("MAC 校验失败：密文可能被篡改");

        Cipher cipher = Cipher.getInstance(CIPHER, PROVIDER);
        cipher.init(Cipher.DECRYPT_MODE, encKey, new IvParameterSpec(encrypted.nonce()));

        return new String(cipher.doFinal(cipherText), StandardCharsets.UTF_8);
    }

    @Override
    public AlgorithmMode algorithmMode() {
        return AlgorithmMode.GM;
    }

    @Override
    public boolean available() {
        return ProviderHolder.AVAILABLE;
    }

    /**
     * 不可用时抛出明确错误。
     */
    private static void ensureAvailable() {
        if (!ProviderHolder.AVAILABLE)
            throw new IllegalStateException(
                    "GM 模式需要 BouncyCastle，请引入 org.bouncycastle:bcprov-jdk18on");
    }

    /**
     * 定长比较，避免时序侧信道。
     *
     * <p>{@code Arrays.equals} 在第一个不同字节就返回，攻击者能通过响应时间
     * 逐字节猜出正确的 MAC。
     *
     * @param expected 期望值
     * @param actual   实际值
     * @return 相等返回 {@code true}
     */
    private static boolean constantTimeEquals(byte[] expected, byte[] actual) {
        if (Objects.isNull(expected) || Objects.isNull(actual))
            return false;

        if (expected.length != actual.length)
            return false;

        int diff = 0;
        for (int i = 0; i < expected.length; i++)
            diff |= expected[i] ^ actual[i];

        return diff == 0;
    }

    /**
     * 延迟初始化的 BouncyCastle 探测结果。
     */
    private static final class ProviderHolder {

        private static final boolean AVAILABLE = detect();

        private ProviderHolder() {
        }

        /**
         * 探测并注册 BouncyCastle。
         *
         * @return 可用返回 {@code true}
         */
        private static boolean detect() {
            try {
                Class.forName("org.bouncycastle.jce.provider.BouncyCastleProvider", false,
                        Thread.currentThread().getContextClassLoader());

                synchronized (GmEncryptionStrategy.class) {
                    if (Objects.isNull(Security.getProvider(PROVIDER)))
                        Security.addProvider(
                                new org.bouncycastle.jce.provider.BouncyCastleProvider());
                }

                if (log.isDebugEnabled())
                    log.debug("[sensitive]-加密-BouncyCastle 已注册，GM 模式可用");
                return true;
            } catch (ClassNotFoundException | LinkageError e) {
                log.warn("[sensitive]-加密-未找到 BouncyCastle，GM 模式不可用；"
                        + "如需国密请引入 org.bouncycastle:bcprov-jdk18on");
                return false;
            }
        }
    }
}
