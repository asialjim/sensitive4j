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
import com.asialjim.sensitive4j.mask.SensitiveType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.dataformat.xml.XmlMapper;
import tools.jackson.dataformat.yaml.YAMLMapper;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 证明 {@link SensitiveModule} 是<b>格式无关</b>的。
 *
 * <h2>为什么这一点值得单独测</h2>
 *
 * <p>它决定了模块的定位：{@code ValueSerializerModifier} 作用在
 * <b>序列化器链</b>上，不在某个具体的数据格式上。所以同一份
 * {@code @Sensitive} 注解，在 JSON、XML、YAML、CBOR、Smile 下都生效。
 *
 * <p>如果将来有人把它改写成"只处理 JSON 的转换器"，这些用例会立刻发现。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
class FormatAgnosticTest {

    /**
     * 被测对象。
     */
    public static class UserDto {

        /**
         * 手机号。
         */
        @Sensitive(SensitiveType.ChineseMobilePhone)
        public String mobile = "13812345678";

        /**
         * 姓名。
         */
        @Sensitive(SensitiveType.ChineseName)
        public String name = "张三丰";
    }

    @Test
    @DisplayName("XML：同样脱敏")
    void xml() {
        XmlMapper mapper = XmlMapper.builder()
                .addModule(new SensitiveModule())
                .build();

        String xml = mapper.writeValueAsString(new UserDto());

        assertTrue(xml.contains("138****5678"), xml);
        assertTrue(xml.contains("张*丰"), xml);
    }

    @Test
    @DisplayName("XML：反序列化同样识别掩码")
    void xmlRoundTrip() {
        XmlMapper mapper = XmlMapper.builder()
                .addModule(new SensitiveModule())
                .build();

        UserDto dto = mapper.readValue(
                "<UserDto><mobile>138****5678</mobile><name>张*丰</name></UserDto>",
                UserDto.class);

        assertNull(dto.mobile);
        assertNull(dto.name);
    }

    @Test
    @DisplayName("YAML：同样脱敏")
    void yaml() {
        YAMLMapper mapper = YAMLMapper.builder()
                .addModule(new SensitiveModule())
                .build();

        String yaml = mapper.writeValueAsString(new UserDto());

        assertTrue(yaml.contains("138****5678"), yaml);
        assertTrue(yaml.contains("张*丰"), yaml);
    }

    @Test
    @DisplayName("YAML：反序列化同样识别掩码")
    void yamlRoundTrip() {
        YAMLMapper mapper = YAMLMapper.builder()
                .addModule(new SensitiveModule())
                .build();

        UserDto dto = mapper.readValue(
                "mobile: 138****5678\nname: 张*丰\n", UserDto.class);

        assertNull(dto.mobile);
        assertNull(dto.name);
    }

    @Test
    @DisplayName("不注册 Module 时所有格式都不生效")
    void withoutModule() {
        // 这是 breaking change 的一面：忘了注册就完全没有防护
        XmlMapper xml = XmlMapper.builder().build();
        YAMLMapper yaml = YAMLMapper.builder().build();

        assertTrue(xml.writeValueAsString(new UserDto()).contains("13812345678"));
        assertTrue(yaml.writeValueAsString(new UserDto()).contains("13812345678"));
    }

    @Test
    @DisplayName("同一份 Module 可以被多个格式复用")
    void sharedModuleInstance() {
        SensitiveModule module = new SensitiveModule();

        XmlMapper xml = XmlMapper.builder().addModule(module).build();
        YAMLMapper yaml = YAMLMapper.builder().addModule(module).build();

        // Module 是无状态的，同一实例可以注册到多个 mapper
        assertTrue(xml.writeValueAsString(new UserDto()).contains("138****5678"));
        assertTrue(yaml.writeValueAsString(new UserDto()).contains("138****5678"));
    }
}
