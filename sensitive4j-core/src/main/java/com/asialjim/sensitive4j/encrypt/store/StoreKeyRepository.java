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
import com.asialjim.sensitive4j.encrypt.SecretKeyRepository;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.security.GeneralSecurityException;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 存储加密用的子密钥。
 *
 * <h2>三把子密钥的用途</h2>
 *
 * <table border="1">
 *   <caption>HKDF 派生的三把密钥</caption>
 *   <tr><th>名称</th><th>用途</th><th>来源</th></tr>
 *   <tr><td>{@code valueKey}</td><td>加密字段值</td><td>主密钥 + {@code store:value:<mode>}</td></tr>
 *   <tr><td>{@code sivKey}</td><td>生成合成 IV</td><td>MAC 密钥 + {@code store:siv:<mode>}</td></tr>
 *   <tr><td>{@code indexKey}</td><td>盲索引 HMAC</td><td>MAC 密钥 + {@code store:index:<mode>}</td></tr>
 * </table>
 *
 * <p>用 HKDF 的 {@code info} 参数做用途隔离——同样的主密钥，不同的 {@code info}
 * 派生出的密钥在计算上互不相关。一处泄露不会波及另外两处。
 *
 * <h2>为什么缓存</h2>
 *
 * <p>HKDF 本身不贵，但每次加解密都跑一遍 HMAC 链没必要。子密钥在应用生命周期内不变，
 * 派生一次存起来即可。<b>轮换主密钥需要重启</b>——这是有意的，
 * 密钥轮换本来就是需要计划的运维动作。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public class StoreKeyRepository {

    /**
     * 合成 IV 的长度。
     */
    private static final int IV_KEY_LEN = 32;

    /**
     * 盲索引 HMAC 密钥的长度。
     */
    private static final int INDEX_KEY_LEN = 32;

    private final SecretKeyRepository delegate;

    private final Map<AlgorithmMode, StoreKeys> cache = new ConcurrentHashMap<>();

    /**
     * @param delegate 主密钥仓储
     */
    public StoreKeyRepository(SecretKeyRepository delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate 不能为空");
    }

    /**
     * 取指定模式的子密钥。
     *
     * @param mode 算法模式
     * @return 子密钥
     */
    public StoreKeys keysOf(AlgorithmMode mode) {
        return this.cache.computeIfAbsent(mode, this::derive);
    }

    /**
     * 派生。
     *
     * @param mode 模式
     * @return 子密钥
     */
    private StoreKeys derive(AlgorithmMode mode) {
        try {
            SecretKeyRepository.KeyTriple pair = this.delegate.keysOf(mode);

            byte[] encIkm = pair.encKey().getEncoded();

            // MODERN 没有独立 MAC 密钥，用加密密钥代替——派生出的 siv/index 密钥
            // 仍然与 valueKey 不同，因为 info 不同
            byte[] macIkm = Objects.isNull(pair.macKey())
                    ? encIkm
                    : pair.macKey().getEncoded();

            int valueKeyBytes = encIkm.length;

            byte[] valueKey = Hkdf.derive(encIkm, null,
                    Hkdf.info("store:value:" + mode.code()), valueKeyBytes);
            byte[] sivKey = Hkdf.derive(macIkm, null,
                    Hkdf.info("store:siv:" + mode.code()), IV_KEY_LEN);
            byte[] indexKey = Hkdf.derive(macIkm, null,
                    Hkdf.info("store:index:" + mode.code()), INDEX_KEY_LEN);

            return new StoreKeys(
                    mode,
                    new SecretKeySpec(valueKey, storeCipherAlgorithm(mode)),
                    sivKey,
                    indexKey);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("存储子密钥派生失败: mode=" + mode.code(), e);
        }
    }

    /**
     * 值加密使用的 JCA 算法名。
     *
     * <p>存储加密要支持等值查询，必须是<b>确定性</b>的，所以用 CBC 而不是 AEAD——
     * AEAD 的 nonce 必须随机，随机的 nonce 让相同明文产生不同密文，
     * 等于放弃了等值查询。
     *
     * <p>完整性由 SQL 层的约束和数据库本身保证，不在这里做认证加密。
     *
     * @param mode 模式
     * @return JCA 算法名
     */
    private static String storeCipherAlgorithm(AlgorithmMode mode) {
        return switch (mode) {
            case GM -> "SM4";
            case MODERN -> "ChaCha20";
        };
    }

    /**
     * 派生出的子密钥。
     *
     * @param mode     算法模式
     * @param valueKey 值加密密钥
     * @param sivKey   合成 IV 密钥
     * @param indexKey 盲索引 HMAC 密钥
     */
    public record StoreKeys(AlgorithmMode mode,
                            SecretKey valueKey,
                            byte[] sivKey,
                            byte[] indexKey) {
    }
}
