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
package com.asialjim.sensitive4j.log;

import com.asialjim.sensitive4j.annotation.Sensitive;
import com.asialjim.sensitive4j.encrypt.AlgorithmMode;
import com.asialjim.sensitive4j.encrypt.EncryptionContext;
import com.asialjim.sensitive4j.encrypt.SecretKeyRepository;
import com.asialjim.sensitive4j.mask.SensitiveType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.crypto.KeyGenerator;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link SensitiveLog} 的格式化行为。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
class SensitiveLogTest {

    /**
     * 带敏感字段的对象。
     */
    public static class User {

        /**
         * 手机号。
         */
        @Sensitive(SensitiveType.ChineseMobilePhone)
        public String mobile;

        /**
         * 姓名。
         */
        @Sensitive(SensitiveType.ChineseName)
        public String name;

        /**
         * 普通字段。
         */
        public String nickname;

        public User(String mobile, String name, String nickname) {
            this.mobile = mobile;
            this.name = name;
            this.nickname = nickname;
        }
    }

    /**
     * 没有敏感字段的对象。
     */
    public static class Plain {

        /**
         * 普通字段。
         */
        public String value = "plain-value";
    }

    @Test
    @DisplayName("对象参数被转成脱敏后的 JSON")
    void objectIsMasked() {
        String line = SensitiveLog.fmt("user login: {}", new User("13812345678", "张三丰", "alice"));

        assertTrue(line.contains("138****5678"), line);
        assertTrue(line.contains("张*丰"), line);
        assertFalse(line.contains("13812345678"), line);

        // 非敏感字段原样保留，日志才有排查价值
        assertTrue(line.contains("alice"), line);
    }

    @Test
    @DisplayName("没有敏感字段的对象按原样序列化")
    void plainObject() {
        String line = SensitiveLog.fmt("payload: {}", new Plain());

        assertTrue(line.contains("plain-value"), line);
    }

    @Test
    @DisplayName("字符串与基本类型不做 JSON 序列化")
    void primitivesPassThrough() {
        // 对字符串做 JSON 序列化只会多出引号
        assertEquals("name=alice", SensitiveLog.fmt("name={}", "alice"));
        assertEquals("count=42", SensitiveLog.fmt("count={}", 42));
        assertEquals("ok=true", SensitiveLog.fmt("ok={}", true));
        assertEquals("level=INFO", SensitiveLog.fmt("level={}", Level.INFO));
    }

    @Test
    @DisplayName("多个参数都处理")
    void multipleArgs() {
        String line = SensitiveLog.fmt("{} logged in, mobile={}",
                "alice", new User("13812345678", "张三丰", "alice"));

        assertTrue(line.startsWith("alice logged in"), line);
        assertTrue(line.contains("138****5678"), line);
    }

    @Test
    @DisplayName("null 参数保持 null")
    void nullArg() {
        assertEquals("value=null", SensitiveLog.fmt("value={}", new Object[]{null}));
    }

    @Test
    @DisplayName("没有参数时原样返回模板")
    void noArgs() {
        assertEquals("plain message", SensitiveLog.fmt("plain message"));
        assertEquals("plain message", SensitiveLog.fmt("plain message", new Object[0]));
    }

    @Test
    @DisplayName("init 之后日志输出可还原的信封")
    void reversibleAfterInit() throws GeneralSecurityException {
        EncryptionContext context = context();

        try {
            SensitiveLog.init(context);

            String line = SensitiveLog.fmt("user: {}", new User("13812345678", "张三丰", "alice"));

            // 日志里是完整信封，检索方可以还原
            assertTrue(line.contains("_mask|"), line);
            // 掩码段仍然可读，肉眼能看出是谁
            assertTrue(line.contains("138****5678"), line);
            // 明文绝不出现
            assertFalse(line.contains("13812345678"), line);

            // 信封能被还原出原文——这是"按手机号精确搜索日志"的前提
            String envelope = line.replaceAll(".*\"mobile\":\"([^\"]*)\".*", "$1");
            assertEquals("13812345678", context.decrypt(envelope));
        } finally {
            // 复位，避免影响其他用例
            SensitiveLog.init(null);
            SensitiveLog.reset();
        }
    }

    @Test
    @DisplayName("模板为 null 时返回 null")
    void nullMessage() {
        assertNull(SensitiveLog.fmt(null, "x"));
    }

    @Test
    @DisplayName("无法序列化的对象不会抛异常")
    void unserializableObject() {
        // 自引用会导致 Jackson 栈溢出
        SelfRef selfRef = new SelfRef();

        String line = SensitiveLog.fmt("bad: {}", selfRef);

        // 关键是不抛异常——日志失败不能把业务搞挂
        assertTrue(line.contains("unserializable") || line.contains("bad:"), line);
    }

    @Test
    @DisplayName("占位符比参数多时保留剩余占位符")
    void morePlaceholdersThanArgs() {
        assertEquals("a=1 b={}", SensitiveLog.fmt("a={} b={}", 1));
    }

    /**
     * 造一个加密门面。
     *
     * @return 门面
     * @throws GeneralSecurityException 密钥不可用
     */
    private static EncryptionContext context() throws GeneralSecurityException {
        SecretKeyRepository repository = mode -> {
            byte[] seed = new byte[32];
            SecureRandom random = SecureRandom.getInstance("SHA1PRNG");
            random.setSeed(seed);

            KeyGenerator generator = KeyGenerator.getInstance("ChaCha20");
            generator.init(256, random);

            return new SecretKeyRepository.KeyTriple(generator.generateKey(), null);
        };

        return new EncryptionContext(repository, AlgorithmMode.MODERN);
    }

    /**
     * 日志级别枚举，用于验证枚举原样输出。
     */
    enum Level {
        /**
         * 信息。
         */
        INFO
    }

    /**
     * 自引用对象，序列化会失败。
     */
    public static class SelfRef {

        /**
         * 指回自己。
         */
        public SelfRef self = this;
    }
}
