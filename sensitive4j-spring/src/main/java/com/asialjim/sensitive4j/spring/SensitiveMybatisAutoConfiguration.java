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

import com.asialjim.sensitive4j.encrypt.store.StoreCipher;
import com.asialjim.sensitive4j.mybatis.StoreEncryptInterceptor;
import org.apache.ibatis.plugin.Interceptor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * 自动注册 MyBatis 拦截器。
 *
 * <p>MyBatis 的 {@code Configuration} 会收集容器里所有 {@link Interceptor} Bean，
 * 声明一个就够。
 *
 * <p>需要 {@link StoreCipher} 已就绪——也就是必须配了
 * {@code sensitive.encrypt.keys}。没配密钥时不注册，{@code @StoreEncrypt} 自然无效，
 * 这是可接受的：那种情况下使用方本来也没打算加密存储。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@AutoConfiguration
@ConditionalOnClass(Interceptor.class)
@ConditionalOnBean(StoreCipher.class)
public class SensitiveMybatisAutoConfiguration {

    /**
     * 存储加解密拦截器。
     *
     * @param cipher 存储加密门面
     * @return 拦截器
     */
    @Bean
    @ConditionalOnMissingBean
    public StoreEncryptInterceptor storeEncryptInterceptor(StoreCipher cipher) {
        return new StoreEncryptInterceptor(cipher);
    }
}
