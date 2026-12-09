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

import com.asialjim.sensitive4j.encrypt.store.StoreCipher;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Signature;
import org.apache.ibatis.session.ResultHandler;
import org.apache.ibatis.session.RowBounds;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Objects;

/**
 * MyBatis 拦截器：入参加密、出参解密。
 *
 * <h2>为什么拦截 {@code Executor} 而不是代理 Mapper</h2>
 *
 * <p>参考实现用的是"给每个 Mapper 套一层动态代理"。问题有三：
 *
 * <ul>
 *   <li>代理返回的是<b>反射拷贝的新实例</b>，不是 MyBatis 原本生成的那个对象——
 *       {@code ==} 判等、子类判断、后续的懒加载都可能出意外</li>
 *   <li>要让 {@code String} 类型的返回值也能解密，得在<b>方法上</b>标
 *       {@code @StoreEncrypt}，但那个注解只允许 {@code FIELD}</li>
 *   <li>每加一个 Mapper 就要多一层代理，启动期开销与 Mapper 数量线性相关</li>
 * </ul>
 *
 * <p>拦截 {@code Executor} 没有这些问题：参数与结果都是<b>原地修改</b>，
 * 业务拿到的就是 MyBatis 本来生成的对象；也不需要注解出现在任何新位置。
 *
 * <h2>拦截点</h2>
 *
 * <ul>
 *   <li>{@code update} —— 覆盖 insert / update / delete，入参加密</li>
 *   <li>{@code query} —— 出参解密</li>
 * </ul>
 *
 * <p><b>不拦截 {@code ResultSetHandler}</b>：那一层拿到的是 JDBC 的
 * {@code ResultSet}，还没映射成对象，处理起来要自己解析列名与类型，远比在
 * {@code Executor} 层改对象复杂。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Intercepts({
        @Signature(
                type = Executor.class,
                method = "update",
                args = {MappedStatement.class, Object.class}),
        @Signature(
                type = Executor.class,
                method = "query",
                args = {MappedStatement.class, Object.class, RowBounds.class, ResultHandler.class})
})
public class StoreEncryptInterceptor implements Interceptor {

    private static final Logger log = LoggerFactory.getLogger(StoreEncryptInterceptor.class);

    private final StoreCipher cipher;

    /**
     * @param cipher 存储加密门面
     */
    public StoreEncryptInterceptor(StoreCipher cipher) {
        this.cipher = Objects.requireNonNull(cipher, "cipher 不能为空");
    }

    @Override
    public Object intercept(Invocation invocation) throws Throwable {
        String method = invocation.getMethod().getName();

        if ("update".equals(method))
            encryptParameters(invocation);

        Object result = invocation.proceed();

        if ("query".equals(method))
            decryptResult(result);

        return result;
    }

    /**
     * 加密入参。
     *
     * @param invocation 调用
     */
    private void encryptParameters(Invocation invocation) {
        Object parameter = invocation.getArgs()[1];

        if (Objects.isNull(parameter))
            return;

        try {
            StoreEncryptWalker.encrypt(parameter, this.cipher);
        } catch (RuntimeException e) {
            // 加密失败必须中断——把明文写进库比"SQL 报错"严重得多
            throw new IllegalStateException("存储加密失败，已中断写操作", e);
        }
    }

    /**
     * 解密出参。
     *
     * @param result 查询结果
     */
    private void decryptResult(Object result) {
        if (Objects.isNull(result))
            return;

        try {
            StoreEncryptWalker.decrypt(result, this.cipher);
        } catch (RuntimeException e) {
            // 解密失败也是致命的：业务会拿到密文当明文用
            throw new IllegalStateException("存储解密失败，查询结果不可用", e);
        }
    }
}
