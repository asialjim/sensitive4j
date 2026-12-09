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

import java.util.List;
import java.util.Objects;

/**
 * 存储加密门面。
 *
 * <p>把值加密与盲索引两块能力收成一个对象，交给 MyBatis 的 Interceptor 使用。
 *
 * <h2>值加密与盲索引的分工</h2>
 *
 * <table border="1">
 *   <caption>两个能力</caption>
 *   <tr><th></th><th>值加密</th><th>盲索引</th></tr>
 *   <tr><td>产物</td><td>密文，替换原字段</td><td>token 串，写入独立的索引列</td></tr>
 *   <tr><td>能否还原</td><td>能</td><td>不能，单向</td></tr>
 *   <tr><td>支持的查询</td><td>等值</td><td>模糊</td></tr>
 * </table>
 *
 * <p>一个字段可以只加密，也可以同时加密 + 建索引。要不要索引由业务决定——
 * 索引列会让存储翻倍，不是所有敏感字段都需要模糊查询。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public class StoreCipher {

    private final AlgorithmMode mode;
    private final StoreEncryptor encryptor;
    private final BlindIndexTokenizer tokenizer;

    /**
     * @param mode      算法模式
     * @param encryptor 值加密器
     * @param tokenizer 盲索引分词器
     */
    public StoreCipher(AlgorithmMode mode,
                       StoreEncryptor encryptor,
                       BlindIndexTokenizer tokenizer) {

        this.mode = Objects.requireNonNull(mode, "mode 不能为空");
        this.encryptor = Objects.requireNonNull(encryptor, "encryptor 不能为空");
        this.tokenizer = Objects.requireNonNull(tokenizer, "tokenizer 不能为空");
    }

    /**
     * @return 当前算法模式
     */
    public AlgorithmMode mode() {
        return this.mode;
    }

    /**
     * 加密字段值。
     *
     * @param plaintext 明文
     * @return 密文
     */
    public String encrypt(String plaintext) {
        return this.encryptor.encrypt(this.mode, plaintext);
    }

    /**
     * 解密字段值。
     *
     * @param cipher 密文
     * @return 明文
     */
    public String decrypt(String cipher) {
        return this.encryptor.decrypt(cipher);
    }

    /**
     * 是否是本方案的存储密文。
     *
     * @param data 值
     * @return 是密文返回 {@code true}
     */
    public boolean isStoreCipher(String data) {
        return StoreEncryptor.isStoreCipher(data);
    }

    /**
     * 生成盲索引列的内容。
     *
     * @param plaintext 明文
     * @return 索引内容
     */
    public String blindIndex(String plaintext) {
        return this.tokenizer.index(this.mode, plaintext);
    }

    /**
     * 把查询关键词转成 token。
     *
     * @param keyword 关键词
     * @return token 列表
     */
    public List<String> queryTokens(String keyword) {
        return this.tokenizer.queryTokens(this.mode, keyword);
    }
}
