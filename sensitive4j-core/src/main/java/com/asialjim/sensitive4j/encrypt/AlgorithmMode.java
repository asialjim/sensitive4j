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

import java.util.Arrays;

/**
 * 算法模式。
 *
 * <h2>两个模式的取舍</h2>
 *
 * <table border="1">
 *   <caption>GM 与 MODERN</caption>
 *   <tr><th></th><th>GM</th><th>MODERN</th></tr>
 *   <tr><td>对称加密</td><td>SM4/CBC</td><td>ChaCha20-Poly1305</td></tr>
 *   <tr><td>完整性</td><td>HmacSM3 独立计算</td><td>AEAD 自带认证标签</td></tr>
 *   <tr><td>密钥数</td><td>2（enc + mac）</td><td>1</td></tr>
 *   <tr><td>额外依赖</td><td>bcprov-jdk18on</td><td>无，JDK 自带</td></tr>
 *   <tr><td>适用</td><td>国密合规要求</td><td>其他所有场景</td></tr>
 * </table>
 *
 * <p>MODERN 的 {@code macAlgorithm} 与 {@code encAlgorithm} 相同只是占位——
 * AEAD 模式的认证标签由 {@code Cipher} 一并产出，不需要独立的 MAC 密钥。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public enum AlgorithmMode {

    /**
     * 国密：SM4 对称加密 + HmacSM3 消息认证。
     *
     * <p>需要同时配置 {@code encKey} 与 {@code macKey}，且 classpath 上要有 BouncyCastle。
     */
    GM("GM", "国密算法(SM4-SM3)", "SM4", "HmacSM3"),

    /**
     * 现代：ChaCha20-Poly1305 认证加密。
     *
     * <p>标签即 MAC，只需 {@code encKey}。JDK 自带，不引入任何第三方加密库。
     */
    MODERN("MODERN", "现代算法(ChaCha20-Poly1305)", "ChaCha20", "ChaCha20");

    /**
     * 模式编码。
     *
     * <p>写进密文信封，<b>大小写敏感</b>——改了它等于改了存储格式，老数据全部解不开。
     */
    private final String code;

    /**
     * 人类可读描述，只用于日志与文档。
     */
    private final String description;

    /**
     * 加密密钥的 JCA 算法名。
     */
    private final String encAlgorithm;

    /**
     * MAC 密钥的 JCA 算法名。
     *
     * <p>MODERN 模式没有独立 MAC，此处与 {@link #encAlgorithm} 相同只是占位。
     */
    private final String macAlgorithm;

    AlgorithmMode(String code, String description, String encAlgorithm, String macAlgorithm) {
        this.code = code;
        this.description = description;
        this.encAlgorithm = encAlgorithm;
        this.macAlgorithm = macAlgorithm;
    }

    /**
     * 按编码查找。
     *
     * @param code 模式编码
     * @return 模式
     * @throws IllegalArgumentException 未知编码
     */
    public static AlgorithmMode fromCode(String code) {
        return Arrays.stream(values())
                .filter(mode -> mode.code.equals(code))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("未知的算法模式: " + code));
    }

    /**
     * @return 模式编码
     */
    public String code() {
        return this.code;
    }

    /**
     * @return 人类可读描述
     */
    public String description() {
        return this.description;
    }

    /**
     * @return 加密密钥的 JCA 算法名
     */
    public String encAlgorithm() {
        return this.encAlgorithm;
    }

    /**
     * @return MAC 密钥的 JCA 算法名
     */
    public String macAlgorithm() {
        return this.macAlgorithm;
    }

    /**
     * 是否需要独立的 MAC 密钥。
     *
     * @return GM 返回 {@code true}，MODERN 返回 {@code false}
     */
    public boolean needsMacKey() {
        return this == GM;
    }
}
