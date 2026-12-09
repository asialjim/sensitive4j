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

import com.asialjim.sensitive4j.encrypt.EncryptionContext;
import com.asialjim.sensitive4j.jackson.SensitiveModule;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import tools.jackson.databind.JacksonModule;

/**
 * 自动注册 Jackson 模块。
 *
 * <h2>为什么这一条不能省</h2>
 *
 * <p>Jackson 3 移除了 {@code @JacksonAnnotationsInside}，{@code @Sensitive} 的生效
 * <b>完全依赖</b> {@link SensitiveModule} 被注册。忘了注册的后果是：JSON 里全是明文，
 * <b>不报任何错</b>。
 *
 * <p>所以在 starter 里自动注册，而不是让使用方记得手动加。
 *
 * <p>Spring Boot 的 Jackson 自动配置会收集容器里所有 {@link JacksonModule} Bean，
 * 声明一个就够了。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@AutoConfiguration
@ConditionalOnClass(JacksonModule.class)
public class SensitiveJacksonAutoConfiguration {

    /**
     * 脱敏模块。
     *
     * <p>加密门面存在时（配了密钥），{@code @Sensitive} 生成可还原的
     * {@code _mask} 信封；不存在时降级为单向打码。
     *
     * @param encryptionProvider 加密门面，可为空
     * @return 模块
     */
    @Bean
    @ConditionalOnMissingBean
    public SensitiveModule sensitiveModule(ObjectProvider<EncryptionContext> encryptionProvider) {
        return new SensitiveModule(encryptionProvider.getIfAvailable());
    }
}
