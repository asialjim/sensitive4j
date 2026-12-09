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
package com.asialjim.sensitive4j.jackson;

import com.asialjim.sensitive4j.annotation.Sensitive;
import com.asialjim.sensitive4j.encrypt.EncryptionContext;
import com.asialjim.sensitive4j.encrypt.EncryptionResult;
import com.asialjim.sensitive4j.mask.SensitiveHandler;
import com.asialjim.sensitive4j.mask.SensitiveType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.ser.std.StdSerializer;

import java.security.GeneralSecurityException;
import java.util.Objects;

/**
 * 序列化时脱敏。
 *
 * <h2>为什么继承 {@link StdSerializer}</h2>
 *
 * <p>Jackson 序列化字符串时要处理转义、引号、编码这些细节。继承 {@code StdSerializer}
 * 之后可以直接用 {@code gen.writeString(...)}，不用自己碰 {@link JsonGenerator}
 * 的原始字节。
 *
 * <h2>为什么每次都重新算掩码</h2>
 *
 * <p>没有缓存。脱敏本身是几次字符串拼接，缓存带来的收益远小于"缓存失效"的风险——
 * 一个字段被反射改了值，缓存还在返回旧掩码。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public class SensitiveSerializer extends StdSerializer<String> {

    private static final Logger log = LoggerFactory.getLogger(SensitiveSerializer.class);

    /**
     * 注解。
     *
     * <p>由 {@link #createContextual} 注入，所以这个序列化器实例是<b>每个字段一份</b>，
     * 不是全局共享。
     */
    private final Sensitive sensitive;

    /**
     * 加密门面，可为 {@code null}。
     *
     * <p>为 {@code null} 时降级为"只打码"——输出 {@code 138****5678} 而不是完整信封。
     * 那种情况下前端拿不到可还原的数据，回传掩码就会被 {@code Masked.NULL} 置空。
     */
    private final EncryptionContext encryption;

    /**
     * Jackson 通过反射创建时用的构造器。
     */
    @SuppressWarnings("unused")
    public SensitiveSerializer() {
        this(null, null);
    }

    /**
     * @param sensitive  注解
     * @param encryption 加密门面，可为 {@code null}
     */
    public SensitiveSerializer(Sensitive sensitive, EncryptionContext encryption) {
        super(String.class);
        this.sensitive = sensitive;
        this.encryption = encryption;
    }

    @Override
    public ValueSerializer<?> createContextual(SerializationContext context,
                                               tools.jackson.databind.BeanProperty property) {

        Sensitive annotation = Objects.isNull(property)
                ? null
                : property.getAnnotation(Sensitive.class);

        return new SensitiveSerializer(annotation, this.encryption);
    }

    @Override
    public void serialize(String value, JsonGenerator gen, SerializationContext context) {

        if (Objects.isNull(value)) {
            gen.writeNull();
            return;
        }

        gen.writeString(mask(value));
    }

    /**
     * 脱敏。
     *
     * <h2>两种输入</h2>
     *
     * <ul>
     *   <li><b>明文</b>——按类型打码</li>
     *   <li><b>密文信封</b>（{@code _mask|...}）——从第六段取掩码。
     *       加密时就把掩码写进去了，前端不需要解密也能看到可读的展示值</li>
     * </ul>
     *
     * @param value 原始值
     * @return 脱敏后的值
     */
    private String mask(String value) {
        if (Objects.isNull(this.sensitive))
            return value;

        // 已经是 _mask 信封（理论上不该发生在实体上，防一手重复包装）
        if (EncryptionResult.isEncrypted(value))
            return EncryptionResult.fromFormattedString(value).mask();

        SensitiveType type = this.sensitive.value();

        // 有加密门面时输出完整信封——前端拿到的既能展示又能原样回传还原
        if (Objects.nonNull(this.encryption)) {
            try {
                return this.encryption.encrypt(value, type);
            } catch (GeneralSecurityException e) {
                // 加密失败不能把明文吐出去，退化成只打码
                log.warn("[sensitive]-序列化-加密失败，降级为掩码: {}", e.getMessage());
                return SensitiveHandler.mask(type, value);
            }
        }

        // 没有加密门面：降级为单向掩码

        // Customer 类型的保留位数与正则来自注解，其他类型用枚举自带的值
        if (SensitiveType.Customer == type)
            return SensitiveHandler.mask(value,
                    this.sensitive.prefix(),
                    this.sensitive.suffix(),
                    this.sensitive.regex(),
                    this.sensitive.match(),
                    source -> SensitiveHandler.maskMiddle(
                            source, this.sensitive.prefix(), this.sensitive.suffix()));

        return SensitiveHandler.mask(type, value);
    }
}
