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

import com.asialjim.sensitive4j.encrypt.EncryptionContext;
import com.asialjim.sensitive4j.jackson.SensitiveModule;
import org.slf4j.helpers.FormattingTuple;
import org.slf4j.helpers.MessageFormatter;
import tools.jackson.databind.json.JsonMapper;

import java.util.Objects;

/**
 * 日志脱敏。
 *
 * <h2>为什么不直接 {@code log.info("user {}", user)}
 *
 * <p>SLF4J 会把 {@code user} 的 {@code toString()} 拼进日志。一个带手机号、
 * 身份证号的 DTO，{@code toString()} 里全是明文——日志文件、日志平台、日志备份
 * 全都留了档。
 *
 * <p>{@link #fmt(String, Object...)} 在格式化<b>之前</b>把非基本类型的参数转成
 * 脱敏后的 JSON，再交给 SLF4J。
 *
 * <h2>用法</h2>
 *
 * <pre>{@code
 * log.info(SensitiveLog.fmt("user login: {}", user));
 * }</pre>
 *
 * <p>不想要这一层包裹的话，用 {@code sensitive4j-log} 提供的 logback 转换器
 * （{@code SensitiveMessageConverter}）让 {@code %msg} 自动处理——代价是它依赖
 * logback，换日志实现就失效了。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public final class SensitiveLog {

    /**
     * 用于把参数对象序列化成脱敏后的 JSON。
     *
     * <p>注册 {@link SensitiveModule} 是必须的——没有它 {@code @Sensitive} 完全不生效，
     * 序列化出来仍是明文。
     *
     * <p>默认不带加密门面，输出纯掩码。{@link #init} 之后换成可还原的信封。
     */
    private static volatile JsonMapper mapper = JsonMapper.builder()
            .addModule(new SensitiveModule())
            .build();

    private SensitiveLog() {
    }

    /**
     * 启用可还原的日志格式。
     *
     * <h2>要在启动时调一次</h2>
     *
     * <p>调用后敏感字段在日志里输出 {@code _mask|...} 完整信封而不是纯掩码。
     * 日志检索方可以用密钥还原出原文——这是排查问题时能按手机号精确搜索的前提。
     *
     * <h2>为什么这不是安全问题</h2>
     *
     * <p>攻击者拿到日志只看到信封，解不开；要解密得先拿到密钥，而密钥保护是整个
     * 敏感数据体系的根基，责任在应用侧。日志格式不改变这个判断。
     *
     * <p>日志平台（ELK / Loki / SLS）本身不需要也不应该持有密钥——解码是
     * <b>检索方</b>的事，它自己提供接口。
     *
     * <h2>不调用会怎样</h2>
     *
     * <p>输出纯掩码 {@code 138****5678}。安全但搜不了——排查时只能精确匹配明文，
     * 而明文根本没进日志。{@code sensitive4j-spring} 会自动调用这个方法。
     *
     * @param encryptionContext 加密门面；{@code null} 时忽略
     */
    public static void init(EncryptionContext encryptionContext) {
        if (Objects.isNull(encryptionContext))
            return;

        mapper = JsonMapper.builder()
                .addModule(new SensitiveModule(encryptionContext))
                .build();
    }

    /**
     * 复位为默认的掩码模式。
     *
     * <p>只用于测试——生产环境不该在启动后再改。
     */
    static void reset() {
        mapper = JsonMapper.builder()
                .addModule(new SensitiveModule())
                .build();
    }

    /**
     * 格式化日志消息，非基本类型的参数会被脱敏。
     *
     * @param message 带 {@code {}} 占位符的模板
     * @param args    参数
     * @return 脱敏后的消息
     */
    public static String fmt(String message, Object... args) {
        if (message == null)
            return null;

        if (args == null || args.length == 0)
            return message;

        Object[] processed = new Object[args.length];

        for (int i = 0; i < args.length; i++)
            processed[i] = sanitize(args[i]);

        FormattingTuple tuple = MessageFormatter.arrayFormat(message, processed);
        return tuple.getMessage();
    }

    /**
     * 把单个参数转成可安全打印的形式。
     *
     * <p>字符串与包装类型原样返回——对它们做 JSON 序列化只会多出引号。
     *
     * <p>对象转 JSON。序列化失败时退回 {@code toString()} 并<b>打码整个串</b>，
     * 因为失败往往意味着这个对象的 {@code toString()} 里有无法预测的内容。
     *
     * @param arg 参数
     * @return 可安全打印的值
     */
    private static Object sanitize(Object arg) {
        if (arg == null || isPlain(arg))
            return arg;

        try {
            return mapper.writeValueAsString(arg);
        } catch (RuntimeException e) {
            return "[unserializable: " + arg.getClass().getSimpleName() + "]";
        }
    }

    /**
     * 是否是不需要处理的简单类型。
     *
     * @param arg 参数
     * @return 简单类型返回 {@code true}
     */
    private static boolean isPlain(Object arg) {
        return arg instanceof CharSequence
                || arg instanceof Number
                || arg instanceof Boolean
                || arg instanceof Character
                || arg instanceof Enum<?>
                || arg instanceof Class<?>;
    }
}
