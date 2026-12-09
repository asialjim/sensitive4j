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

/**
 * 盲索引切分粒度。
 *
 * <h2>这是什么</h2>
 *
 * <p>"支持模糊查询"和"字段加密"是矛盾的：加密后 {@code LIKE '%张%'} 就查不到了。
 *
 * <p>盲索引的做法是把明文切成 n 元组，每个元组用 HMAC 变成一个定长 token，
 * 存进独立的索引列。查询时把关键词按同样方式切成 token，用 {@code LIKE} 匹配索引列。
 *
 * <h2>粒度的取舍</h2>
 *
 * <table border="1">
 *   <caption>三档粒度</caption>
 *   <tr><th></th><th>索引大小</th><th>能匹配的最短关键词</th><th>假阳性</th></tr>
 *   <tr><td>UNIGRAM</td><td>最大（每字符一个）</td><td>1</td><td>最多</td></tr>
 *   <tr><td>BIGRAM</td><td>适中</td><td>2</td><td>较少</td></tr>
 *   <tr><td>TRIGRAM</td><td>最小</td><td>3</td><td>最少</td></tr>
 * </table>
 *
 * <p>默认 {@link #BIGRAM}：中文姓名、地址这类字段，两字以上的查询覆盖了绝大多数场景，
 * 索引膨胀也在可接受范围。
 *
 * <p><b>假阳性是必然的</b>——token 匹配只说明"含有相同的 n 元组"，不保证是同一个词。
 * 最终结果要靠业务层再过滤一次，或者接受这种误差。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public enum BlindIndexGranularity {

    /**
     * 单字符。
     */
    UNIGRAM(1),

    /**
     * 二元组。
     */
    BIGRAM(2),

    /**
     * 三元组。
     */
    TRIGRAM(3);

    private final int n;

    BlindIndexGranularity(int n) {
        this.n = n;
    }

    /**
     * @return 每组的字符数
     */
    public int n() {
        return this.n;
    }
}
