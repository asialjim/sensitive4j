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
package com.asialjim.sensitive4j.logback;

import ch.qos.logback.classic.pattern.MessageConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.asialjim.sensitive4j.log.SensitiveLog;

/**
 * logback 的 {@code %msg} 转换器：日志参数自动脱敏。
 *
 * <h2>怎么接上</h2>
 *
 * <pre>{@code
 * <conversionRule conversionWord="msg"
 *                 converterClass="com.asialjim.sensitive4j.logback.SensitiveMessageConverter"/>
 *
 * <pattern>%d{HH:mm:ss} %-5level %msg%n</pattern>
 * }</pre>
 *
 * <p><b>为什么不做成自动注册</b>：logback 的
 * {@code ch.qos.logback.core.spi.Configurator} SPI 是 1.5.14 以后才有的，
 * 而覆盖 {@code PatternLayout.DEFAULT_CONVERTER_MAP} 又是全局副作用——
 * 业务自己写的 {@code %msg} 转换器会被静默替换掉。
 *
 * <p>一行 {@code conversionRule} 换来的是"看得见、可撤销"，比暗中改全局映射好。
 *
 * <h2>为什么能拿到原始参数</h2>
 *
 * <p>{@link ILoggingEvent#getFormattedMessage()} 返回的已经是拼好的串，参数信息丢了。
 * 但 {@link ILoggingEvent#getArgumentArray()} 保留了原始对象数组——这才是能做脱敏的
 * 那一层。
 *
 * <h2>局限</h2>
 *
 * <p>只对 logback 有效。换 log4j2 或 JUL 就失效了，那时应该用
 * {@code SensitiveLog.fmt(...)} 显式包裹。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public class SensitiveMessageConverter extends MessageConverter {

    @Override
    public String convert(ILoggingEvent event) {

        Object[] args = event.getArgumentArray();

        // 没有参数（直接 log.info("...") ）时没有可脱敏的东西
        if (args == null || args.length == 0)
            return super.convert(event);

        return SensitiveLog.fmt(event.getMessage(), args);
    }
}
