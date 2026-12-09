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
import tools.jackson.core.Version;
import tools.jackson.databind.*;
import tools.jackson.databind.deser.BeanDeserializerBuilder;
import tools.jackson.databind.deser.SettableBeanProperty;
import tools.jackson.databind.deser.ValueDeserializerModifier;
import tools.jackson.databind.ser.BeanPropertyWriter;
import tools.jackson.databind.ser.ValueSerializerModifier;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;

/**
 * 把 {@link Sensitive} 注解接到 Jackson 的序列化/反序列化链上。
 *
 * <h2>为什么用 Module 而不是注解内嵌</h2>
 *
 * <p>Jackson 2 里自定义注解可以通过 {@code @JacksonAnnotationsInside} 展开内嵌的
 * {@code @JsonSerialize}。Jackson 3 <b>移除了这个注解</b>——直接标在字段上的
 * {@code @JsonSerialize} 实测也不生效（试过：A 直接标、B 标自定义注解、
 * C private 字段加 getter，三种写法输出都是原值）。
 *
 * <p>{@link ValueSerializerModifier} / {@link ValueDeserializerModifier} 是官方给
 * "按字段定制序列化器"留的口子。它在 Jackson 构建序列化器链的<b>早期</b>介入，
 * 通过 {@link BeanPropertyWriter#assignSerializer} 直接替换，不依赖任何注解展开机制。
 *
 * <h2>用法</h2>
 *
 * <pre>{@code
 * JsonMapper mapper = JsonMapper.builder()
 *         .addModule(new SensitiveModule())
 *         .build();
 * }</pre>
 *
 * <p>Spring Boot 里注册成 {@code Module} Bean 即可。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public class SensitiveModule extends JacksonModule {

    /**
     * 模块名。
     */
    private static final String NAME = "sensitive4j";

    /**
     * 模块版本。
     */
    private static final Version VERSION = new Version(1, 0, 0, null,
            "com.asialjim.sensitive4j", "sensitive4j-jackson");

    @Override
    public String getModuleName() {
        return NAME;
    }

    @Override
    public Version version() {
        return VERSION;
    }

    /**
     * 加密门面，可为 {@code null}。
     *
     * <p>为 {@code null} 时 {@code @Sensitive} 降级为"单向打码"——只脱敏不加密。
     * 那种模式下前端拿到的是 {@code 138****5678}，回传后会被置空而不是还原。
     */
    private final EncryptionContext encryption;

    /**
     * 不带加密的模块。
     *
     * <p>只做脱敏，不生成 {@code _mask} 信封。日志场景用这个。
     */
    public SensitiveModule() {
        this(null);
    }

    /**
     * @param encryption 加密门面，可为 {@code null}
     */
    public SensitiveModule(EncryptionContext encryption) {
        this.encryption = encryption;
    }

    @Override
    public void setupModule(SetupContext context) {
        context.addSerializerModifier(new SensitiveSerializerModifier(this.encryption));
        context.addDeserializerModifier(new SensitiveDeserializerModifier(this.encryption));
    }

    /**
     * 序列化侧的定制。
     *
     * <p>遍历 Bean 的所有属性，发现 {@link Sensitive} 就替换掉序列化器。
     */
    static class SensitiveSerializerModifier extends ValueSerializerModifier {

        private final EncryptionContext encryption;

        SensitiveSerializerModifier(EncryptionContext encryption) {
            this.encryption = encryption;
        }

        @Override
        public List<BeanPropertyWriter> changeProperties(SerializationConfig config,
                                                         BeanDescription.Supplier bean,
                                                         List<BeanPropertyWriter> writers) {

            for (BeanPropertyWriter writer : writers) {
                Sensitive annotation = writer.getAnnotation(Sensitive.class);

                if (Objects.isNull(annotation))
                    continue;

                // 泛型擦除：assignSerializer 收 ValueSerializer<Object>，
                // 而我们的序列化器只处理 String，运行时类型由 Jackson 保证
                @SuppressWarnings("unchecked")
                ValueSerializer<Object> serializer =
                        (ValueSerializer<Object>) (ValueSerializer<?>) new SensitiveSerializer(annotation, this.encryption);

                writer.assignSerializer(serializer);
            }

            return writers;
        }
    }

    /**
     * 反序列化侧的定制。
     *
     * <p>反序列化没有 {@code assignSerializer} 那样的就地赋值，只能遍历
     * {@link BeanDeserializerBuilder#getProperties()}，对每个带注解的属性用
     * {@link SettableBeanProperty#withValueDeserializer} 造一个新属性，
     * 再 {@code addOrReplaceProperty} 换回去。
     */
    static class SensitiveDeserializerModifier extends ValueDeserializerModifier {

        private final EncryptionContext encryption;

        SensitiveDeserializerModifier(EncryptionContext encryption) {
            this.encryption = encryption;
        }

        @Override
        public BeanDeserializerBuilder updateBuilder(DeserializationConfig config,
                                                     BeanDescription.Supplier bean,
                                                     BeanDeserializerBuilder builder) {

            List<SettableBeanProperty> replaced = new ArrayList<>();
            Iterator<SettableBeanProperty> properties = builder.getProperties();

            while (properties.hasNext()) {
                SettableBeanProperty property = properties.next();

                if (Objects.isNull(property.getAnnotation(Sensitive.class)))
                    continue;

                // 不能边遍历边改，先收集
                replaced.add(property);
            }

            for (SettableBeanProperty property : replaced) {
                Sensitive annotation = property.getAnnotation(Sensitive.class);
                SensitiveDeserializer deserializer = new SensitiveDeserializer(annotation, this.encryption);

                builder.addOrReplaceProperty(
                        property.withValueDeserializer(deserializer), true);
            }

            return builder;
        }
    }
}
