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
import com.asialjim.sensitive4j.encrypt.SecretKeyRepository;
import com.asialjim.sensitive4j.encrypt.store.BlindIndexTokenizer;
import com.asialjim.sensitive4j.encrypt.store.StoreCipher;
import com.asialjim.sensitive4j.encrypt.store.StoreEncryptor;
import com.asialjim.sensitive4j.encrypt.store.StoreKeyRepository;
import com.asialjim.sensitive4j.log.SensitiveLog;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * 加密相关的装配。
 *
 * <p>只在配置了 {@code sensitive.encrypt.keys[0].enc-key} 时启用——没有密钥就没什么
 * 可加密的。这种情况下 {@code @Sensitive} 的脱敏照常工作，它不需要密钥。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@AutoConfiguration
@EnableConfigurationProperties(SensitiveProperties.class)
public class SensitiveAutoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(SensitiveAutoConfiguration.class);

    /**
     * 密钥仓储。
     *
     * @param properties 配置
     * @return 仓储
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "sensitive.encrypt", name = "keys[0].enc-key")
    public SecretKeyRepository sensitiveKeyRepository(SensitiveProperties properties) {
        if (log.isDebugEnabled())
            log.debug("[sensitive]-装配-加密模式={} 密钥数={}",
                    properties.getEncrypt().getMode(),
                    properties.getEncrypt().getKeys().size());

        return new ConfiguredKeyRepository(properties);
    }

    /**
     * 传输层加密门面。
     *
     * <p>同时把门面交给 {@code SensitiveLog}——日志里输出可还原的信封，
     * 排查问题时才能按手机号精确搜索。
     *
     * @param repository 密钥仓储
     * @param properties 配置
     * @return 门面
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "sensitive.encrypt", name = "keys[0].enc-key")
    public EncryptionContext sensitiveEncryptionContext(SecretKeyRepository repository,
                                                        SensitiveProperties properties) {
        EncryptionContext context =
                new EncryptionContext(repository, properties.getEncrypt().getMode());

        SensitiveLog.init(context);

        if (log.isDebugEnabled())
            log.debug("[sensitive]-装配-日志输出可还原信封");

        return context;
    }

    /**
     * 存储层的子密钥。
     *
     * @param repository 主密钥仓储
     * @return 子密钥仓储
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "sensitive.encrypt", name = "keys[0].enc-key")
    public StoreKeyRepository sensitiveStoreKeyRepository(SecretKeyRepository repository) {
        return new StoreKeyRepository(repository);
    }

    /**
     * 存储加密门面。
     *
     * @param keyRepository 子密钥仓储
     * @param properties    配置
     * @return 门面
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "sensitive.encrypt", name = "keys[0].enc-key")
    public StoreCipher sensitiveStoreCipher(StoreKeyRepository keyRepository,
                                            SensitiveProperties properties) {
        SensitiveProperties.Encrypt encrypt = properties.getEncrypt();

        return new StoreCipher(
                encrypt.getMode(),
                new StoreEncryptor(keyRepository),
                new BlindIndexTokenizer(keyRepository,
                        encrypt.getBlindIndexGranularity(),
                        encrypt.getTokenLength()));
    }
}
