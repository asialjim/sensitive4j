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
package com.asialjim.sensitive4j.encrypt.store;

import com.asialjim.sensitive4j.encrypt.AlgorithmMode;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.ChaCha20ParameterSpec;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.Security;
import java.security.spec.AlgorithmParameterSpec;
import java.util.Arrays;
import java.util.Base64;
import java.util.Objects;

/**
 * 存储列的确定性加密。
 *
 * <h2>为什么必须确定性</h2>
 *
 * <p>数据库里的敏感字段经常要参与查询：
 *
 * <pre>{@code SELECT * FROM user WHERE id_card = ?}</pre>
 *
 * <p>如果每次加密都用随机 IV，同一张身份证每次加密结果不同，这个查询永远匹配不上。
 * 所以 IV 必须由明文<b>确定性地</b>算出来——这就是 SIV（Synthetic IV）：
 *
 * <pre>{@code iv = HMAC-SHA256(sivKey, plaintext)[0..16]}</pre>
 *
 * <p>相同明文 → 相同 IV → 相同密文 → 等值查询可行。
 *
 * <h2>代价必须说清楚</h2>
 *
 * <p><b>确定性加密泄露"两个值是否相等"</b>。攻击者拿到整张表，能看出哪些用户的
 * 身份证号相同、哪些不同，即使他解不开任何一个。
 *
 * <p>这是为了等值查询必须付的代价。无法接受这个泄露的字段，用传输层的
 * {@code EncryptionContext}（随机 nonce）而不是这里。
 *
 * <h2>密文格式</h2>
 *
 * <pre>{@code _st:<Base64URL(version(1) | mode(1) | iv(16) | cipher)>}</pre>
 *
 * <p>前缀 {@code _st:} 与传输层的 {@code _mask|} 区分开——两者的密文不通用，
 * 混在一起会导致"用错了密钥"这种难以定位的问题。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public class StoreEncryptor {

    /**
     * 存储密文前缀。
     *
     * <p>与传输层的 {@code _mask |} 区分：两者的密文和密钥体系不通用。
     */
    public static final String PREFIX = "_st:";

    /**
     * 格式版本。
     *
     * <p>将来如果改格式（比如换 IV 长度），老数据靠这一位识别。
     */
    private static final byte VERSION = 1;

    /**
     * IV 长度。
     */
    private static final int IV_LEN = 16;

    /**
     * SIV 的 HMAC 算法。
     */
    private static final String SIV_MAC = "HmacSHA256";

    /**
     * BouncyCastle 的 Provider 名。
     */
    private static final String PROVIDER = "BC";

    private final StoreKeyRepository keyRepository;

    /**
     * @param keyRepository 子密钥仓储
     */
    public StoreEncryptor(StoreKeyRepository keyRepository) {
        this.keyRepository = Objects.requireNonNull(keyRepository, "keyRepository 不能为空");
    }

    /**
     * 是否是本方案生成的存储密文。
     *
     * @param data 值
     * @return 是密文返回 {@code true}
     */
    public static boolean isStoreCipher(String data) {
        return Objects.nonNull(data) && data.startsWith(PREFIX);
    }

    /**
     * 加密。
     *
     * <p>已经是密文的值原样返回——重复加密会让数据变成"密文的密文"，
     * 解密一次得到的是密文而不是明文，排查起来很痛苦。
     *
     * @param mode      算法模式
     * @param plaintext 明文
     * @return 密文
     */
    public String encrypt(AlgorithmMode mode, String plaintext) {
        if (Objects.isNull(plaintext) || plaintext.isEmpty())
            return plaintext;

        if (isStoreCipher(plaintext))
            return plaintext;

        try {
            StoreKeyRepository.StoreKeys keys = this.keyRepository.keysOf(mode);
            byte[] plain = plaintext.getBytes(StandardCharsets.UTF_8);

            byte[] iv = syntheticIv(keys.sivKey(), plain);
            byte[] cipherText = transform(Cipher.ENCRYPT_MODE, keys, iv, plain);

            byte[] out = new byte[2 + IV_LEN + cipherText.length];
            out[0] = VERSION;
            out[1] = (byte) mode.ordinal();
            System.arraycopy(iv, 0, out, 2, IV_LEN);
            System.arraycopy(cipherText, 0, out, 2 + IV_LEN, cipherText.length);

            return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(out);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("存储加密失败: mode=" + mode.code(), e);
        }
    }

    /**
     * 解密。
     *
     * @param cipher 密文
     * @return 明文；不是密文的值原样返回
     */
    public String decrypt(String cipher) {
        if (Objects.isNull(cipher) || cipher.isEmpty() || !isStoreCipher(cipher))
            return cipher;

        try {
            byte[] raw = Base64.getUrlDecoder().decode(cipher.substring(PREFIX.length()));

            byte version = raw[0];
            if (version != VERSION)
                throw new IllegalStateException("不支持的存储密文版本: " + version);

            AlgorithmMode mode = AlgorithmMode.values()[raw[1]];
            byte[] iv = Arrays.copyOfRange(raw, 2, 2 + IV_LEN);
            byte[] cipherText = Arrays.copyOfRange(raw, 2 + IV_LEN, raw.length);

            StoreKeyRepository.StoreKeys keys = this.keyRepository.keysOf(mode);
            byte[] plain = transform(Cipher.DECRYPT_MODE, keys, iv, cipherText);

            return new String(plain, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("存储解密失败", e);
        }
    }

    /**
     * 合成 IV。
     *
     * <p>取 HMAC-SHA256 输出的前 16 字节。IV 由明文决定，这是确定性的来源。
     *
     * @param sivKey 合成 IV 密钥
     * @param plain  明文
     * @return 16 字节 IV
     * @throws GeneralSecurityException HMAC 不可用
     */
    private static byte[] syntheticIv(byte[] sivKey, byte[] plain) throws GeneralSecurityException {
        Mac mac = Mac.getInstance(SIV_MAC);
        mac.init(new SecretKeySpec(sivKey, SIV_MAC));

        return Arrays.copyOf(mac.doFinal(plain), IV_LEN);
    }

    /**
     * 执行加密或解密。
     *
     * @param opMode 操作模式
     * @param keys   子密钥
     * @param iv     IV
     * @param input  输入
     * @return 输出
     * @throws GeneralSecurityException 加解密失败
     */
    private static byte[] transform(int opMode,
                                    StoreKeyRepository.StoreKeys keys,
                                    byte[] iv,
                                    byte[] input) throws GeneralSecurityException {

        Cipher cipher = createCipher(keys.mode());
        cipher.init(opMode, keys.valueKey(), ivSpec(keys.mode(), iv));

        return cipher.doFinal(input);
    }

    /**
     * 按模式构造参数规格。
     *
     * <p><b>ChaCha20 不接受 {@link IvParameterSpec}</b>——它要求
     * {@link ChaCha20ParameterSpec}，nonce 固定 12 字节加一个初始 counter。
     * SM4 则相反，只认 16 字节的 {@link IvParameterSpec}。
     *
     * <p>密文格式里 IV 段固定 16 字节，MODERN 只用前 12——多占的 4 字节换来两种
     * 模式共用一个信封格式，值得。
     *
     * @param mode 模式
     * @param iv   合成 IV（16 字节）
     * @return 参数规格
     */
    private static AlgorithmParameterSpec ivSpec(AlgorithmMode mode, byte[] iv) {
        return switch (mode) {
            // counter 用 1 而不是 0：避免与"SIV 全零"这种退化情况撞车
            case MODERN -> new ChaCha20ParameterSpec(Arrays.copyOf(iv, 12), 1);
            case GM -> new IvParameterSpec(iv);
        };
    }

    /**
     * 按模式创建 Cipher。
     *
     * @param mode 模式
     * @return Cipher
     * @throws GeneralSecurityException 算法不可用
     */
    private static Cipher createCipher(AlgorithmMode mode) throws GeneralSecurityException {
        return switch (mode) {
            case GM -> {
                // SM4 不在标准 JDK 里，必须走 BouncyCastle
                if (Objects.isNull(Security.getProvider(PROVIDER)))
                    throw new GeneralSecurityException(
                            "GM 模式的存储加密需要 BouncyCastle，请引入 org.bouncycastle:bcprov-jdk18on");
                yield Cipher.getInstance("SM4/CBC/PKCS5Padding", PROVIDER);
            }
            case MODERN -> Cipher.getInstance("ChaCha20/None/NoPadding");
        };
    }
}
