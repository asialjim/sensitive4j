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
import com.asialjim.sensitive4j.encrypt.store.BlindIndexGranularity;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * {@code sensitive.*} 配置。
 *
 * <h2>密钥不设默认值</h2>
 *
 * <p>{@code enc-key} 缺失时启动失败，而不是用一个硬编码的默认值。
 * 一个"加密了但密钥是默认值"的系统，比不加密更危险——它给人一种"已经保护好了"
 * 的错觉，而实际上任何拿到源码的人都能解开。
 *
 * <h2>密钥格式</h2>
 *
 * <p>Base64。长度按模式要求：
 *
 * <ul>
 *   <li>MODERN（ChaCha20）：32 字节，Base64 后 44 字符</li>
 *   <li>GM（SM4）：16 字节，Base64 后 24 字符</li>
 *   <li>GM 的 mac-key（HmacSM3）：任意长度，建议 32 字节</li>
 * </ul>
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@ConfigurationProperties(prefix = "sensitive")
public class SensitiveProperties {

    /**
     * 加密配置。
     */
    private Encrypt encrypt = new Encrypt();

    /**
     * @return 加密配置
     */
    public Encrypt getEncrypt() {
        return this.encrypt;
    }

    /**
     * @param encrypt 加密配置
     */
    public void setEncrypt(Encrypt encrypt) {
        this.encrypt = encrypt;
    }

    /**
     * 加密配置。
     */
    public static class Encrypt {

        /**
         * 当前使用的算法模式。
         *
         * <p>默认 {@link AlgorithmMode#MODERN}——JDK 自带，不需要额外依赖。
         */
        private AlgorithmMode mode = AlgorithmMode.MODERN;

        /**
         * 各模式的密钥。
         *
         * <p>可以同时配多个模式的密钥：切模式时老数据还能读出来。
         */
        private List<Key> keys = new ArrayList<>();

        /**
         * 盲索引切分粒度。
         */
        private BlindIndexGranularity blindIndexGranularity = BlindIndexGranularity.BIGRAM;

        /**
         * 盲索引 token 的 Base64 字符数。
         */
        private int tokenLength = 8;

        /**
         * @return 当前模式
         */
        public AlgorithmMode getMode() {
            return this.mode;
        }

        /**
         * @param mode 当前模式
         */
        public void setMode(AlgorithmMode mode) {
            this.mode = mode;
        }

        /**
         * @return 密钥列表
         */
        public List<Key> getKeys() {
            return this.keys;
        }

        /**
         * @param keys 密钥列表
         */
        public void setKeys(List<Key> keys) {
            this.keys = Objects.isNull(keys) ? new ArrayList<>() : keys;
        }

        /**
         * @return 盲索引粒度
         */
        public BlindIndexGranularity getBlindIndexGranularity() {
            return this.blindIndexGranularity;
        }

        /**
         * @param granularity 盲索引粒度
         */
        public void setBlindIndexGranularity(BlindIndexGranularity granularity) {
            this.blindIndexGranularity = granularity;
        }

        /**
         * @return token 长度
         */
        public int getTokenLength() {
            return this.tokenLength;
        }

        /**
         * @param tokenLength token 长度
         */
        public void setTokenLength(int tokenLength) {
            this.tokenLength = tokenLength;
        }
    }

    /**
     * 一个模式的密钥。
     */
    public static class Key {

        /**
         * 模式。
         */
        private AlgorithmMode mode = AlgorithmMode.MODERN;

        /**
         * 加密密钥的 Base64。
         */
        private String encKey;

        /**
         * MAC 密钥的 Base64。
         *
         * <p>GM 模式必填，MODERN 模式忽略。
         */
        private String macKey;

        /**
         * @return 模式
         */
        public AlgorithmMode getMode() {
            return this.mode;
        }

        /**
         * @param mode 模式
         */
        public void setMode(AlgorithmMode mode) {
            this.mode = mode;
        }

        /**
         * @return 加密密钥
         */
        public String getEncKey() {
            return this.encKey;
        }

        /**
         * @param encKey 加密密钥
         */
        public void setEncKey(String encKey) {
            this.encKey = encKey;
        }

        /**
         * @return MAC 密钥
         */
        public String getMacKey() {
            return this.macKey;
        }

        /**
         * @param macKey MAC 密钥
         */
        public void setMacKey(String macKey) {
            this.macKey = macKey;
        }
    }
}
