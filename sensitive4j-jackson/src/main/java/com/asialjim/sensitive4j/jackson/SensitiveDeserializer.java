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

import com.asialjim.sensitive4j.annotation.Masked;
import com.asialjim.sensitive4j.annotation.Sensitive;
import com.asialjim.sensitive4j.encrypt.EncryptionContext;
import com.asialjim.sensitive4j.encrypt.EncryptionResult;
import com.asialjim.sensitive4j.mask.SensitiveType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.BeanProperty;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

import java.security.GeneralSecurityException;
import java.util.Objects;

/**
 * 反序列化时识别掩码值。
 *
 * <h2>要解决的问题</h2>
 *
 * <p>前端拿到的敏感字段是掩码（{@code 138****5678}）。用户改了别的字段后整体提交，
 * 掩码值也跟着回来。直接当新值写库，真实号码就永久丢了。
 *
 * <h2>三种策略</h2>
 *
 * <ul>
 *   <li>{@link Masked#NULL}（默认）——置 null，配合 ORM 的"null 不更新"保持原值</li>
 *   <li>{@link Masked#REJECT}——抛异常，适合"提交里不该有掩码"的场景</li>
 *   <li>{@link Masked#KEEP}——原样保留掩码串，只用于纯展示的 DTO</li>
 * </ul>
 *
 * <h2>怎么判断是掩码</h2>
 *
 * <p>看是不是符合"该类型的掩码形态"——把真实值按同样的规则打码，结果如果一致，
 * 说明传回来的就是掩码。
 *
 * <p>比单纯的"包含星号"更准确：一个真实值为 {@code a*b} 的姓名字段不会被误判，
 * 因为它打码后是 {@code a*b}（长度不足时全遮）以外的形态。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public class SensitiveDeserializer extends ValueDeserializer<String> {

    private static final Logger log = LoggerFactory.getLogger(SensitiveDeserializer.class);

    /**
     * 掩码字符。
     */
    private static final char MASK_CHAR = '*';

    private final Sensitive sensitive;

    /**
     * 加密门面，可为 {@code null}。
     */
    private final EncryptionContext encryption;

    /**
     * Jackson 反射创建用。
     */
    @SuppressWarnings("unused")
    public SensitiveDeserializer() {
        this(null, null);
    }

    /**
     * @param sensitive  注解
     * @param encryption 加密门面，可为 {@code null}
     */
    public SensitiveDeserializer(Sensitive sensitive, EncryptionContext encryption) {
        this.sensitive = sensitive;
        this.encryption = encryption;
    }

    @Override
    public ValueDeserializer<?> createContextual(DeserializationContext context, BeanProperty property) {

        Sensitive annotation = Objects.isNull(property)
                ? null
                : property.getAnnotation(Sensitive.class);

        return new SensitiveDeserializer(annotation, this.encryption);
    }

    @Override
    public String deserialize(JsonParser parser, DeserializationContext context) {

        String value = parser.getValueAsString();

        if (Objects.isNull(value) || value.isEmpty())
            return value;

        // _mask 信封：前端原样回传的完整数据，解密还原成明文。
        // 这是"前端只展示、不改动"的正常路径
        if (EncryptionResult.isEncrypted(value))
            return decryptEnvelope(value);

        if (!isMasked(value))
            return value;

        return applyMaskedPolicy(value);
    }

    /**
     * 解密信封。
     *
     * <p>没有加密门面时无法还原，按 {@link Masked} 策略处理——此时信封里的掩码
     * 与"纯掩码"同义，都不该覆盖库里的原值。
     *
     * @param envelope 密文信封
     * @return 明文
     */
    private String decryptEnvelope(String envelope) {
        if (Objects.isNull(this.encryption)) {
            log.warn("[sensitive]-反序列化-收到 _mask 信封但没有加密门面，无法还原");

            String mask = EncryptionResult.fromFormattedString(envelope).mask();
            return Objects.isNull(mask) ? null : applyMaskedPolicy(mask);
        }

        try {
            return this.encryption.decrypt(envelope);
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException("敏感字段解密失败: " + e.getMessage(), e);
        }
    }

    /**
     * 按策略处理掩码值。
     *
     * @param value 掩码值
     * @return 策略结果
     */
    private String applyMaskedPolicy(String value) {
        Masked policy = Objects.isNull(this.sensitive)
                ? Masked.NULL
                : this.sensitive.masked();

        return switch (policy) {
            case NULL -> {
                if (log.isDebugEnabled())
                    log.debug("[sensitive]-反序列化-掩码值置空 value={}", value);
                yield null;
            }
            case REJECT -> throw new IllegalArgumentException(
                    "字段不接受掩码值，请提交真实数据: " + value);
            case KEEP -> value;
        };
    }

    /**
     * 判断一个值是不是掩码。
     *
     * <p>判据：含 {@value #MASK_CHAR}，<b>并且</b>不符合该类型的合法性正则——
     * 真实的手机号不会有星号，所以"含星号且不合法"基本可以断定是掩码。
     *
     * <p>{@link SensitiveType#Customer} 没有固定正则（由使用方给），
     * 退回"含星号即掩码"的判断。
     *
     * @param value 待判断的值
     * @return 是掩码返回 {@code true}
     */
    private boolean isMasked(String value) {
        // 密文信封不是掩码——它是完整的数据，要原样进库
        if (EncryptionResult.isEncrypted(value))
            return false;

        if (value.indexOf(MASK_CHAR) < 0)
            return false;

        SensitiveType type = Objects.isNull(this.sensitive)
                ? SensitiveType.Customer
                : this.sensitive.value();

        // 内置类型：含星号且不满足正则 → 掩码
        if (type.matchRequired())
            return !value.matches(type.regex());

        // 自定义类型：没有可靠的正则，含星号即视为掩码
        return true;
    }
}
