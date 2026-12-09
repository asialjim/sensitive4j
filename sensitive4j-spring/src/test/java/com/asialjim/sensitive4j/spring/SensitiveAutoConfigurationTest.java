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

import com.asialjim.sensitive4j.encrypt.AlgorithmMode;
import com.asialjim.sensitive4j.encrypt.EncryptionContext;
import com.asialjim.sensitive4j.encrypt.SecretKeyRepository;
import com.asialjim.sensitive4j.encrypt.store.BlindIndexGranularity;
import com.asialjim.sensitive4j.encrypt.store.StoreCipher;
import com.asialjim.sensitive4j.jackson.SensitiveModule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.ConfigurationPropertiesAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 自动装配与配置绑定。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
class SensitiveAutoConfigurationTest {

    /**
     * 32 字节密钥的 Base64（ChaCha20 要求 256 bit）。
     */
    private static final String ENC_KEY =
            Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());

    /**
     * Base64 密钥的两条属性。
     */
    private static final String KEY_PROPERTIES = String.join(",",
            "sensitive.encrypt.mode=MODERN",
            "sensitive.encrypt.keys[0].mode=MODERN",
            "sensitive.encrypt.keys[0].enc-key=" + ENC_KEY);

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    ConfigurationPropertiesAutoConfiguration.class,
                    SensitiveAutoConfiguration.class,
                    SensitiveJacksonAutoConfiguration.class));

    @Test
    @DisplayName("配置了密钥时装配出整套加密组件")
    void wiresEncryptionWhenKeyPresent() {
        this.runner
                .withPropertyValues(KEY_PROPERTIES.split(","))
                .run(context -> {
                    assertNotNull(context.getBean(SecretKeyRepository.class));
                    assertNotNull(context.getBean(EncryptionContext.class));
                    assertNotNull(context.getBean(StoreCipher.class));

                    assertEquals(AlgorithmMode.MODERN,
                            context.getBean(EncryptionContext.class).mode());
                });
    }

    @Test
    @DisplayName("没配密钥时加密组件全部缺席，但脱敏模块照常注册")
    void noKeyNoEncryption() {
        this.runner.run(context -> {
            assertTrue(context.getBeansOfType(SecretKeyRepository.class).isEmpty());
            assertTrue(context.getBeansOfType(EncryptionContext.class).isEmpty());
            assertTrue(context.getBeansOfType(StoreCipher.class).isEmpty());

            // 脱敏不需要密钥，仍然可用
            assertNotNull(context.getBean(SensitiveModule.class));
        });
    }

    @Test
    @DisplayName("Jackson 模块被自动注册——忘了注册 @Sensitive 就完全无效")
    void registersJacksonModule() {
        this.runner.run(context ->
                assertTrue(context.containsBean("sensitiveModule")));
    }

    @Test
    @DisplayName("盲索引参数从配置绑定")
    void bindsBlindIndexSettings() {
        this.runner
                .withPropertyValues(KEY_PROPERTIES.split(","))
                .withPropertyValues(
                        "sensitive.encrypt.blind-index-granularity=TRIGRAM",
                        "sensitive.encrypt.token-length=16")
                .run(context -> {
                    SensitiveProperties properties = context.getBean(SensitiveProperties.class);

                    assertEquals(BlindIndexGranularity.TRIGRAM,
                            properties.getEncrypt().getBlindIndexGranularity());
                    assertEquals(16, properties.getEncrypt().getTokenLength());

                    // 配置真的生效了：token 长度 16
                    StoreCipher cipher = context.getBean(StoreCipher.class);
                    String index = cipher.blindIndex("张三丰同学");
                    for (String token : index.trim().split("\\s+"))
                        assertEquals(16, token.length());
                });
    }

    @Test
    @DisplayName("密钥解码：Base64 内容原样还原")
    void keyDecoded() {
        this.runner
                .withPropertyValues(KEY_PROPERTIES.split(","))
                .run(context -> {
                    SecretKeyRepository repository = context.getBean(SecretKeyRepository.class);
                    byte[] actual = repository.keysOf(AlgorithmMode.MODERN).encKey().getEncoded();

                    assertArrayEquals("0123456789abcdef0123456789abcdef".getBytes(), actual);
                });
    }

    @Test
    @DisplayName("密钥不是合法 Base64 时启动失败")
    void invalidBase64Fails() {
        this.runner
                .withPropertyValues(
                        "sensitive.encrypt.mode=MODERN",
                        "sensitive.encrypt.keys[0].mode=MODERN",
                        "sensitive.encrypt.keys[0].enc-key=not-a-base64!!!")
                .run(context -> assertNotNull(context.getStartupFailure()));
    }

    @Test
    @DisplayName("GM 模式缺 mac-key 时启动失败")
    void gmRequiresMacKey() {
        this.runner
                .withPropertyValues(
                        "sensitive.encrypt.mode=GM",
                        "sensitive.encrypt.keys[0].mode=GM",
                        "sensitive.encrypt.keys[0].enc-key=" + ENC_KEY)
                .run(context -> assertNotNull(context.getStartupFailure()));
    }

    @Test
    @DisplayName("ConfiguredKeyRepository 拒绝空密钥列表")
    void rejectsEmptyKeys() {
        SensitiveProperties properties = new SensitiveProperties();

        assertThrows(IllegalStateException.class,
                () -> new ConfiguredKeyRepository(properties));
    }

    @Test
    @DisplayName("ConfiguredKeyRepository 取未配置的模式时明确报错")
    void unknownMode() {
        SensitiveProperties properties = new SensitiveProperties();
        SensitiveProperties.Key key = new SensitiveProperties.Key();
        key.setMode(AlgorithmMode.MODERN);
        key.setEncKey(ENC_KEY);
        properties.getEncrypt().setKeys(java.util.List.of(key));

        ConfiguredKeyRepository repository = new ConfiguredKeyRepository(properties);

        assertThrows(IllegalStateException.class, () -> repository.keysOf(AlgorithmMode.GM));
    }

    @Test
    @DisplayName("可以同时配多个模式的密钥，切换算法时老数据仍可读")
    void multipleModes() {
        String sm4Key = Base64.getEncoder().encodeToString("0123456789abcdef".getBytes());
        String macKey = Base64.getEncoder().encodeToString("fedcba9876543210fedcba9876543210".getBytes());

        this.runner
                .withPropertyValues(
                        "sensitive.encrypt.mode=MODERN",
                        "sensitive.encrypt.keys[0].mode=MODERN",
                        "sensitive.encrypt.keys[0].enc-key=" + ENC_KEY,
                        "sensitive.encrypt.keys[1].mode=GM",
                        "sensitive.encrypt.keys[1].enc-key=" + sm4Key,
                        "sensitive.encrypt.keys[1].mac-key=" + macKey)
                .run(context -> {
                    SecretKeyRepository repository = context.getBean(SecretKeyRepository.class);

                    // 两个模式都能取到
                    assertNotNull(repository.keysOf(AlgorithmMode.MODERN));
                    assertNotNull(repository.keysOf(AlgorithmMode.GM));
                });
    }
}
