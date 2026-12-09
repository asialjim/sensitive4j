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
package com.asialjim.sensitive4j.spring;

import com.asialjim.sensitive4j.encrypt.AlgorithmMode;
import com.asialjim.sensitive4j.encrypt.SecretKeyRepository;

import javax.crypto.spec.SecretKeySpec;
import java.util.*;

/**
 * 从配置读密钥。
 *
 * <h2>启动期校验</h2>
 *
 * <p>所有配置的密钥在构造时一次性解码并校验长度。缺失或格式错误立刻抛异常，
 * 而不是等到第一次读写数据库。
 *
 * <h2>为什么允许配多个模式</h2>
 *
 * <p>从国密切到现代算法时，历史数据仍然是 GM 加密的，需要 GM 的密钥才能读出来。
 * 配两个模式的密钥，切模式时老数据照常可读，新数据用新算法。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public class ConfiguredKeyRepository implements SecretKeyRepository {

    /**
     * 各模式的密钥。
     */
    private final Map<AlgorithmMode, KeyTriple> keys = new EnumMap<>(AlgorithmMode.class);

    /**
     * @param properties 配置
     */
    public ConfiguredKeyRepository(SensitiveProperties properties) {
        Objects.requireNonNull(properties, "properties 不能为空");

        List<SensitiveProperties.Key> configured = properties.getEncrypt().getKeys();

        if (Objects.isNull(configured) || configured.isEmpty())
            throw new IllegalStateException(
                    "未配置 sensitive.encrypt.keys，存储加密无法启用");

        for (SensitiveProperties.Key key : configured)
            this.keys.put(key.getMode(), toTriple(key));
    }

    @Override
    public KeyTriple keysOf(AlgorithmMode mode) {
        KeyTriple triple = this.keys.get(mode);

        if (Objects.isNull(triple))
            throw new IllegalStateException(
                    "没有配置 " + mode + " 模式的密钥，请在 sensitive.encrypt.keys 里补上");

        return triple;
    }

    /**
     * 配置项转密钥对。
     *
     * @param key 配置
     * @return 密钥对
     */
    private static KeyTriple toTriple(SensitiveProperties.Key key) {
        AlgorithmMode mode = key.getMode();

        if (Objects.isNull(key.getEncKey()) || key.getEncKey().isBlank())
            throw new IllegalStateException(
                    "sensitive.encrypt.keys[" + mode + "].enc-key 不能为空");

        byte[] encBytes = decode(mode, "enc-key", key.getEncKey());

        byte[] macBytes = null;
        if (mode.needsMacKey()) {
            if (Objects.isNull(key.getMacKey()) || key.getMacKey().isBlank())
                throw new IllegalStateException(
                        "sensitive.encrypt.keys[" + mode + "].mac-key 不能为空");

            macBytes = decode(mode, "mac-key", key.getMacKey());
        }

        return new KeyTriple(
                new SecretKeySpec(encBytes, mode.encAlgorithm()),
                Objects.isNull(macBytes) ? null : new SecretKeySpec(macBytes, mode.macAlgorithm()));
    }

    /**
     * 解码 Base64 并校验长度。
     *
     * @param mode  模式，用于错误信息
     * @param name  字段名
     * @param value Base64 值
     * @return 字节
     */
    private static byte[] decode(AlgorithmMode mode, String name, String value) {
        try {
            byte[] bytes = Base64.getDecoder().decode(value);

            if (bytes.length == 0)
                throw new IllegalStateException(
                        "sensitive.encrypt.keys[" + mode + "]." + name + " 解码后为空");

            return bytes;
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(
                    "sensitive.encrypt.keys[" + mode + "]." + name + " 不是合法的 Base64", e);
        }
    }
}
