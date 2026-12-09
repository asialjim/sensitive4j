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

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;

/**
 * HKDF（RFC 5869）：从主密钥派生子密钥。
 *
 * <h2>为什么要派生而不是直接用主密钥</h2>
 *
 * <p>存储加密需要三把用途不同的密钥：值加密、合成 IV、盲索引 HMAC。三把都用同一把
 * 主密钥的话，任何一处泄露都会波及另外两处。
 *
 * <p>HKDF 用 {@code info} 参数做<b>用途隔离</b>——同样的主密钥，不同的 {@code info}
 * 派生出的密钥在计算上互不相关。轮换主密钥时三把子密钥一起换，不需要分别管理。
 *
 * <h2>为什么不用 {@code SecretKeyFactory} 的 PBKDF2</h2>
 *
 * <p>PBKDF2 是为"从低熵口令派生"设计的，故意做得很慢（几十万次迭代）。
 * 我们的输入是已经高熵的随机密钥，慢没有任何收益，只会拖慢每次加解密。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
final class Hkdf {

    /**
     * 底层哈希。
     */
    private static final String HMAC = "HmacSHA256";

    /**
     * 哈希输出长度。
     */
    private static final int HASH_LEN = 32;

    private Hkdf() {
    }

    /**
     * 派生密钥。
     *
     * @param ikm    输入密钥材料（主密钥字节）
     * @param salt   盐，可为 {@code null}
     * @param info   用途标识，决定派生出哪一把
     * @param length 需要的字节数
     * @return 派生出的密钥字节
     * @throws GeneralSecurityException HMAC 不可用
     */
    public static byte[] derive(byte[] ikm, byte[] salt, byte[] info, int length)
            throws GeneralSecurityException {

        byte[] prk = extract(salt, ikm);
        return expand(prk, info, length);
    }

    /**
     * 把用途字符串转成 {@code info} 的字节形式。
     *
     * @param purpose 用途标识
     * @return 字节
     */
    public static byte[] info(String purpose) {
        return purpose.getBytes(StandardCharsets.UTF_8);
    }

    /**
     * HKDF-Extract：把任意长度的密钥材料压成定长的 PRK。
     *
     * @param salt 盐
     * @param ikm  密钥材料
     * @return PRK
     * @throws GeneralSecurityException HMAC 不可用
     */
    private static byte[] extract(byte[] salt, byte[] ikm) throws GeneralSecurityException {
        // RFC 5869：salt 为空时用全零
        byte[] actualSalt = salt == null || salt.length == 0
                ? new byte[HASH_LEN]
                : salt;

        return hmac(actualSalt, ikm);
    }

    /**
     * HKDF-Expand：把 PRK 拉长到目标长度。
     *
     * @param prk    PRK
     * @param info   用途标识
     * @param length 目标长度
     * @return 派生结果
     * @throws GeneralSecurityException HMAC 不可用
     */
    private static byte[] expand(byte[] prk, byte[] info, int length) throws GeneralSecurityException {
        if (length <= 0)
            throw new IllegalArgumentException("length 必须为正");

        // 单次 HMAC 最多产出 HASH_LEN 字节，超过要分块
        int blocks = (length + HASH_LEN - 1) / HASH_LEN;
        if (blocks > 255)
            throw new IllegalArgumentException("length 过大，HKDF 最多 255 个块");

        byte[] result = new byte[length];
        byte[] previous = new byte[0];
        int offset = 0;

        for (int i = 1; i <= blocks; i++) {
            // T(i) = HMAC(PRK, T(i-1) || info || i)
            byte[] input = new byte[previous.length + info.length + 1];
            System.arraycopy(previous, 0, input, 0, previous.length);
            System.arraycopy(info, 0, input, previous.length, info.length);
            input[input.length - 1] = (byte) i;

            previous = hmac(prk, input);

            int copy = Math.min(HASH_LEN, length - offset);
            System.arraycopy(previous, 0, result, offset, copy);
            offset += copy;
        }

        Arrays.fill(previous, (byte) 0);
        return result;
    }

    /**
     * @param key  密钥
     * @param data 数据
     * @return HMAC 结果
     * @throws GeneralSecurityException HMAC 不可用
     */
    private static byte[] hmac(byte[] key, byte[] data) throws GeneralSecurityException {
        Mac mac = Mac.getInstance(HMAC);
        mac.init(new SecretKeySpec(key, HMAC));
        return mac.doFinal(data);
    }
}
