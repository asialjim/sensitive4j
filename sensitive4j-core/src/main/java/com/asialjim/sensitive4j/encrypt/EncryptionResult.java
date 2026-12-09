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

import java.util.Base64;
import java.util.Objects;

/**
 * 加密结果的密文信封。
 *
 * <h2>格式</h2>
 *
 * <pre>{@code _mask|<mode>|<nonce>|<cipher>|<mac>|<mask>}</pre>
 *
 * <p>六段，用 {@code |} 分隔（末尾不再补分隔符，否则会多出一个空段），各段都是 Base64URL（无填充差异，URL 安全，可以直接进
 * JSON 和数据库而不用再转义）。
 *
 * <h2>为什么把掩码也放进来</h2>
 *
 * <p>一个敏感字段同时有两种表示需求：<b>存的时候要密文</b>（安全），
 * <b>展示的时候要掩码</b>（可读）。如果两者分开存，业务代码每次都要
 * "判断这次是存还是展示"，很容易漏。
 *
 * <p>把掩码拼在密文后面，同一个字段既能解密还原、又能直接展示——由读取方决定要不要
 * 往后取。代价是存储多占几十字节。
 *
 * <h2>为什么带模式段</h2>
 *
 * <p>国密改现代算法时不需要迁移历史数据：每条密文自己说明用哪个模式加密的，
 * 解密时按段里的模式选策略。
 *
 * @param algorithmMode 加密时使用的模式
 * @param nonce         随机数/IV
 * @param encrypt       密文
 * @param mac           认证标签；MODERN 模式下为空数组
 * @param mask          展示用的掩码，可为 {@code null}
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public record EncryptionResult(AlgorithmMode algorithmMode,
                               byte[] nonce,
                               byte[] encrypt,
                               byte[] mac,
                               String mask) {

    /**
     * 信封前缀。
     *
     * <p>用来和明文区分——读到没有这个前缀的值就说明字段还没加密过。
     */
    public static final String PREFIX = "_mask";

    /**
     * 分隔符。
     */
    private static final String SEPARATOR = "|";

    /**
     * 信封的段数。
     */
    private static final int SEGMENTS = 6;

    /**
     * 只带密文的信封。
     *
     * @param algorithmMode 模式
     * @param nonce         随机数
     * @param encrypt       密文
     * @param mac           认证标签
     */
    public EncryptionResult(AlgorithmMode algorithmMode, byte[] nonce, byte[] encrypt, byte[] mac) {
        this(algorithmMode, nonce, encrypt, mac, null);
    }

    /**
     * 是否是一个密文信封。
     *
     * @param source 待判断的值
     * @return 是密文返回 {@code true}
     */
    public static boolean isEncrypted(String source) {
        if (Objects.isNull(source) || source.isBlank())
            return false;

        return source.startsWith(PREFIX + SEPARATOR)
                && source.split("\\|", -1).length == SEGMENTS;
    }

    /**
     * 序列化成字符串。
     *
     * @return 信封字符串
     */
    public String toFormattedString() {
        return PREFIX + SEPARATOR
                + this.algorithmMode.code() + SEPARATOR
                + encode(this.nonce) + SEPARATOR
                + encode(this.encrypt) + SEPARATOR
                + encode(this.mac) + SEPARATOR
                + (this.mask == null ? "" : this.mask);
    }

    /**
     * 解析信封。
     *
     * @param formatted 信封字符串
     * @return 解析结果
     * @throws IllegalArgumentException 格式不合法
     */
    public static EncryptionResult fromFormattedString(String formatted) {
        if (!isEncrypted(formatted))
            throw new IllegalArgumentException("不是合法的密文信封");

        String[] parts = formatted.split("\\|", -1);

        return new EncryptionResult(
                AlgorithmMode.fromCode(parts[1]),
                decode(parts[2]),
                decode(parts[3]),
                decode(parts[4]),
                parts[5].isEmpty() ? null : parts[5]);
    }

    /**
     * 取掩码。
     *
     * @return 掩码；没有返回 {@code null}
     */
    @Override
    public String mask() {
        return this.mask;
    }

    /**
     * @param bytes 字节
     * @return Base64URL 字符串；{@code null} 返回空串
     */
    private static String encode(byte[] bytes) {
        if (Objects.isNull(bytes) || bytes.length == 0)
            return "";
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /**
     * @param text Base64URL 字符串
     * @return 字节；空串返回空数组
     */
    private static byte[] decode(String text) {
        if (Objects.isNull(text) || text.isEmpty())
            return new byte[0];
        return Base64.getUrlDecoder().decode(text);
    }

    /**
     * <b>不打印密文本身</b>：{@code toString()} 可能进日志，密文和解密后的明文一样敏感。
     *
     * @return 只含模式的描述
     */
    @Override
    public String toString() {
        return "EncryptionResult[" + this.algorithmMode.code()
                + ", cipherLength=" + (this.encrypt == null ? 0 : this.encrypt.length) + "]";
    }
}
