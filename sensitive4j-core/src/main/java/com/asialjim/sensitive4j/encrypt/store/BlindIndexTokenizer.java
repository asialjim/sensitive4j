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

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.*;

/**
 * 盲索引分词器。
 *
 * <h2>解决什么</h2>
 *
 * <p>字段加密后 {@code LIKE '%关键词%'} 就失效了。盲索引把明文切成 n 元组，
 * 每段用 HMAC 变成定长 token 存进独立的索引列；查询时把关键词按同样方式切分，
 * 用 {@code LIKE} 匹配索引列。
 *
 * <h2>token 的形态</h2>
 *
 * <p>每个 token 用<b>空格包裹</b>：{@code " aB3xY9 "}。索引列整体是
 * {@code " t1  t2  t3 "}（token 之间有空格）。
 *
 * <p>为什么要两侧空格？因为 {@code LIKE '%abc%'} 会跨 token 边界误匹配——
 * {@code "abcd" + "bcde"} 拼出的串里含有 {@code "cdbc"}，但原文并没有这个片段。
 * 两边加空格后 {@code LIKE '% abc %'} 只能命中完整的 token。
 *
 * <h2>假阳性</h2>
 *
 * <p>token 匹配只说明"含有相同的 n 元组"，不保证是同一个词。粒度越细假阳性越多。
 * 最终结果需要业务层再过滤，或者接受这种误差。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public class BlindIndexTokenizer {

    /**
     * HMAC 算法。
     */
    private static final String HMAC = "HmacSHA256";

    /**
     * token 两侧与之间的分隔符。
     */
    private static final char SEP = ' ';

    private final StoreKeyRepository keyRepository;
    private final BlindIndexGranularity granularity;
    private final int tokenLength;

    /**
     * @param keyRepository 子密钥仓储
     * @param granularity   切分粒度
     * @param tokenLength   token 的 Base64 字符数
     */
    public BlindIndexTokenizer(StoreKeyRepository keyRepository,
                               BlindIndexGranularity granularity,
                               int tokenLength) {

        this.keyRepository = Objects.requireNonNull(keyRepository, "keyRepository 不能为空");
        this.granularity = Objects.requireNonNull(granularity, "granularity 不能为空");

        if (tokenLength <= 0)
            throw new IllegalArgumentException("tokenLength 必须为正，实际 " + tokenLength);

        this.tokenLength = tokenLength;
    }

    /**
     * 生成索引列的内容。
     *
     * @param mode      算法模式
     * @param plaintext 明文
     * @return 索引内容；空输入返回空串
     */
    public String index(AlgorithmMode mode, String plaintext) {
        String normalized = normalize(plaintext);
        if (normalized.isEmpty())
            return "";

        byte[] key = this.keyRepository.keysOf(mode).indexKey();

        // LinkedHashSet：去重但保留出现顺序，让同一条记录的索引内容稳定
        Set<String> tokens = new LinkedHashSet<>();
        for (String gram : grams(normalized))
            tokens.add(token(key, gram));

        return SEP + String.join(String.valueOf(SEP), tokens) + SEP;
    }

    /**
     * 把查询关键词转成 token 列表。
     *
     * <p>每个 token 已经用空格包裹，可以直接用在
     * {@code LIKE '%' || ? || '%'} 的条件里。
     *
     * @param mode    算法模式
     * @param keyword 关键词
     * @return token 列表；关键词短于粒度时返回空列表
     */
    public List<String> queryTokens(AlgorithmMode mode, String keyword) {
        String normalized = normalize(keyword);

        if (normalized.isEmpty() || normalized.length() < this.granularity.n())
            return List.of();

        byte[] key = this.keyRepository.keysOf(mode).indexKey();

        List<String> tokens = new ArrayList<>();
        for (String gram : grams(normalized))
            tokens.add(SEP + token(key, gram) + SEP);

        return tokens;
    }

    /**
     * 切分成 n 元组。
     *
     * <p>文本短于粒度时整体作为一个 token——否则一个两字的关键词在 TRIGRAM 下
     * 一个 token 都切不出来，等于完全查不到。
     *
     * @param text 已归一化的文本
     * @return n 元组列表
     */
    private List<String> grams(String text) {
        int n = this.granularity.n();

        if (text.length() <= n)
            return List.of(text);

        List<String> grams = new ArrayList<>(text.length() - n + 1);
        for (int i = 0; i + n <= text.length(); i++)
            grams.add(text.substring(i, i + n));

        return grams;
    }

    /**
     * 把一段文本变成一个定长 token。
     *
     * @param key  索引密钥
     * @param gram n 元组
     * @return Base64URL token，截断到 {@code tokenLength}
     */
    private String token(byte[] key, String gram) {
        try {
            Mac mac = Mac.getInstance(HMAC);
            mac.init(new SecretKeySpec(key, HMAC));

            String encoded = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(mac.doFinal(gram.getBytes(StandardCharsets.UTF_8)));

            return encoded.length() <= this.tokenLength
                    ? encoded
                    : encoded.substring(0, this.tokenLength);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("盲索引 token 生成失败", e);
        }
    }

    /**
     * 归一化：小写并去掉首尾空白。
     *
     * <p>不做更激进的归一化（去标点、全角半角转换）——那些规则业务相关性太强，
     * 库不该替使用方决定。
     *
     * @param text 原始文本
     * @return 归一化结果；{@code null} 返回空串
     */
    private static String normalize(String text) {
        if (Objects.isNull(text))
            return "";
        return text.strip().toLowerCase();
    }
}
