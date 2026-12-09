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

import com.asialjim.sensitive4j.mask.SensitiveHandler;
import com.asialjim.sensitive4j.mask.SensitiveType;

import javax.crypto.SecretKey;
import java.security.GeneralSecurityException;
import java.util.Objects;

/**
 * 加密门面。
 *
 * <p>把"选策略 + 取密钥 + 加解密"三步收成一个对象。业务代码只需要
 * {@code context.encrypt(plaintext)}，不用关心当前用的是国密还是现代算法。
 *
 * <h2>为什么每次调用都取一次密钥</h2>
 *
 * <p>{@link SecretKeyRepository} 的实现可能是从 KMS / 配置中心拉的，也可能带缓存。
 * 门面层不缓存密钥——缓存策略是仓储实现的事，在这里再缓一层会让密钥轮换变复杂。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public class EncryptionContext {

    private final SecretKeyRepository keyRepository;
    private final AlgorithmMode mode;

    /**
     * @param keyRepository 密钥仓储
     * @param mode          算法模式
     */
    public EncryptionContext(SecretKeyRepository keyRepository, AlgorithmMode mode) {
        this.keyRepository = Objects.requireNonNull(keyRepository, "keyRepository 不能为空");
        this.mode = Objects.requireNonNull(mode, "mode 不能为空");
    }

    /**
     * @return 当前使用的算法模式
     */
    public AlgorithmMode mode() {
        return this.mode;
    }

    /**
     * 加密。
     *
     * @param plaintext 明文
     * @return 密文信封字符串
     * @throws GeneralSecurityException 加密失败
     */
    public String encrypt(String plaintext) throws GeneralSecurityException {
        return encrypt(plaintext, null);
    }

    /**
     * 加密，并把展示用的掩码一并写进信封。
     *
     * <h2>为什么掩码要放进信封</h2>
     *
     * <p>加密字段有两种表示需求：<b>存的时候要密文</b>（安全），
     * <b>展示的时候要掩码</b>（可读）。把掩码拼在信封第六段，
     * 读取方按需取用——存库时整串入库，返回给前端时只取掩码段。
     *
     * <p>不这么做的话，业务代码每次都要"先判断这次是存还是展示，再决定解密还是打码"，
     * 漏一处就是把密文或者明文暴露出去。
     *
     * @param plaintext 明文
     * @param maskType  掩码类型；{@code null} 表示不生成掩码
     * @return 密文信封字符串
     * @throws GeneralSecurityException 加密失败
     */
    public String encrypt(String plaintext, SensitiveType maskType) throws GeneralSecurityException {
        Objects.requireNonNull(plaintext, "plaintext 不能为空");

        EncryptionStrategy strategy = EncryptionStrategyFactory.of(this.mode);
        SecretKeyTriple keys = keysOf(this.mode);

        EncryptionResult result = strategy.encrypt(plaintext, keys.encKey(), keys.macKey());

        if (Objects.isNull(maskType))
            return result.toFormattedString();

        String mask = SensitiveHandler.mask(maskType, plaintext);

        return new EncryptionResult(result.algorithmMode(), result.nonce(),
                result.encrypt(), result.mac(), mask).toFormattedString();
    }

    /**
     * 解密。
     *
     * <p><b>按信封里的模式解密</b>，不是按当前配置的模式——老数据是用旧算法加密的，
     * 换了算法之后它们仍然要能读出来。
     *
     * @param formatted 密文信封
     * @return 明文
     * @throws GeneralSecurityException 解密失败或完整性校验不通过
     */
    public String decrypt(String formatted) throws GeneralSecurityException {
        if (!EncryptionResult.isEncrypted(formatted))
            throw new IllegalArgumentException("不是合法的密文信封");

        EncryptionResult result = EncryptionResult.fromFormattedString(formatted);
        EncryptionStrategy strategy = EncryptionStrategyFactory.of(result.algorithmMode());
        SecretKeyTriple keys = keysOf(result.algorithmMode());

        return strategy.decrypt(result, keys.encKey(), keys.macKey());
    }

    /**
     * 判断一个值是否是密文。
     *
     * @param source 值
     * @return 是密文返回 {@code true}
     */
    public boolean isEncrypted(String source) {
        return EncryptionResult.isEncrypted(source);
    }

    /**
     * 取信封里的展示掩码。
     *
     * <p>看不到密文本身也能安全地展示——这正是把掩码放进信封的目的。
     *
     * @param source 密文信封
     * @return 掩码；不是信封或没有掩码时返回 {@code null}
     */
    public static String maskOf(String source) {
        if (!EncryptionResult.isEncrypted(source))
            return null;

        return EncryptionResult.fromFormattedString(source).mask();
    }

    /**
     * 按模式取密钥。
     *
     * @param mode 模式
     * @return 一对密钥
     * @throws GeneralSecurityException 密钥不可用
     */
    private SecretKeyTriple keysOf(AlgorithmMode mode) throws GeneralSecurityException {
        SecretKeyRepository.KeyTriple triple = this.keyRepository.keysOf(mode);

        if (mode.needsMacKey() && Objects.isNull(triple.macKey()))
            throw new IllegalStateException("算法模式 " + mode + " 需要 macKey，但仓储没有提供");

        return new SecretKeyTriple(triple.encKey(), triple.macKey());
    }

    /**
     * 内部用的密钥对。
     *
     * @param encKey 加密密钥
     * @param macKey MAC 密钥
     */
    private record SecretKeyTriple(SecretKey encKey, SecretKey macKey) {
    }
}
