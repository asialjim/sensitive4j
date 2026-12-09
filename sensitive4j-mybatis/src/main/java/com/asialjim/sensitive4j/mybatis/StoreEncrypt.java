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
package com.asialjim.sensitive4j.mybatis;

import java.lang.annotation.*;

/**
 * 标记一个字段落库时要加密。
 *
 * <h2>与 {@code @Sensitive} 的区别</h2>
 *
 * <table border="1">
 *   <caption>两个注解</caption>
 *   <tr><th></th><th>{@code @Sensitive}</th><th>{@code @StoreEncrypt}</th></tr>
 *   <tr><td>作用层</td><td>JSON 序列化</td><td>MyBatis 读写</td></tr>
 *   <tr><td>产物</td><td>掩码，不可还原</td><td>密文，可还原</td></tr>
 *   <tr><td>能否查询</td><td>否</td><td>等值（密文确定）；模糊（盲索引）</td></tr>
 * </table>
 *
 * <p>两者可以同时标在同一个字段上：写入时 {@code @StoreEncrypt} 加密，
 * 读出后 {@code @Sensitive} 在 JSON 层脱敏。
 *
 * <h2>用法</h2>
 *
 * <pre>{@code
 * public class UserEntity {
 *
 *     @StoreEncrypt
 *     private String idCard;                  // 只加密，支持 = 查询
 *
 *     @StoreEncrypt(searchable = true)
 *     private String name;                    // 加密 + 盲索引，支持 LIKE 查询
 * }
 * }</pre>
 *
 * <p>{@code searchable = true} 时，加密器会同时把明文切成 n 元组写入
 * {@link #blindIndexField()} 指定的列。<b>那个列必须在实体里有对应字段</b>，
 * 且类型是 {@code String}。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Documented
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface StoreEncrypt {

    /**
     * 是否生成盲索引以支持模糊查询。
     *
     * <p>打开后存储翻倍——索引列和值列一样大。只有确实需要模糊查询的字段才开。
     *
     * @return 需要索引返回 {@code true}
     */
    boolean searchable() default false;

    /**
     * 盲索引写入哪个字段。
     *
     * <p>默认是原字段名加 {@code Idx} 后缀：{@code name} → {@code nameIdx}。
     *
     * @return 索引字段名
     */
    String blindIndexField() default "";
}
