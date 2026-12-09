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
package com.asialjim.sensitive4j.annotation;

import com.asialjim.sensitive4j.mask.SensitiveType;
import tools.jackson.databind.annotation.JsonDeserialize;
import tools.jackson.databind.annotation.JsonSerialize;

import java.lang.annotation.*;

/**
 * 标记一个字段是敏感数据，序列化时自动脱敏。
 *
 * <h2>双向行为</h2>
 *
 * <table border="1">
 *   <caption>序列化与反序列化</caption>
 *   <tr><th>方向</th><th>输入</th><th>输出</th></tr>
 *   <tr><td>序列化（出）</td><td>{@code 13812345678}</td><td>{@code 138****5678}</td></tr>
 *   <tr><td>反序列化（入）</td><td>{@code 13812345678}</td><td>{@code 13812345678}</td></tr>
 *   <tr><td>反序列化（入）</td><td>{@code 138****5678}</td><td>按 {@link #masked()} 处理</td></tr>
 * </table>
 *
 * <h2>为什么反向要检测掩码</h2>
 *
 * <p>前端拿到的是掩码，整体提交回来时掩码也跟着回来。直接把 {@code 138****5678}
 * 当新值写库，真实号码就永久丢了。默认的 {@link Masked#NULL} 会把它置空，
 * 配合 ORM 的"null 不更新"让未修改的字段保持原值。
 *
 * <h2>用法</h2>
 *
 * <pre>{@code
 * public class UserDto {
 *
 *     @Sensitive(SensitiveType.ChineseMobilePhone)
 *     private String mobile;
 *
 *     @Sensitive(SensitiveType.ChineseCitizenIdCard)
 *     private String idCard;
 *
 *     @Sensitive(value = SensitiveType.Customer, prefix = 2, suffix = 2, regex = "^[A-Z]\d{6}$")
 *     private String employeeNo;
 * }
 * }</pre>
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Documented
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
@JsonSerialize(using = com.asialjim.sensitive4j.jackson.SensitiveSerializer.class)
@JsonDeserialize(using = com.asialjim.sensitive4j.jackson.SensitiveDeserializer.class)
public @interface Sensitive {

    /**
     * 敏感数据类型。
     *
     * @return 类型
     */
    SensitiveType value();

    /**
     * 保留前几位。
     *
     * <p><b>只对 {@link SensitiveType#Customer} 生效</b>，其他类型取枚举自带值。
     *
     * @return 保留位数
     */
    int prefix() default 1;

    /**
     * 保留后几位。
     *
     * <p><b>只对 {@link SensitiveType#Customer} 生效</b>。
     *
     * @return 保留位数
     */
    int suffix() default 1;

    /**
     * 自定义校验正则。
     *
     * <p><b>只对 {@link SensitiveType#Customer} 生效</b>。
     *
     * @return 正则；空串表示不校验
     */
    String regex() default "";

    /**
     * 是否校验正则。
     *
     * <p><b>只对 {@link SensitiveType#Customer} 生效</b>，其他类型恒为强制校验。
     *
     * @return 校验返回 {@code true}
     */
    boolean match() default true;

    /**
     * 反序列化遇到掩码值时的处理策略。
     *
     * @return 策略
     */
    Masked masked() default Masked.NULL;
}
