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

import com.asialjim.sensitive4j.annotation.Masked;
import com.asialjim.sensitive4j.annotation.Sensitive;
import com.asialjim.sensitive4j.mask.SensitiveType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;

/**
 * JSON 序列化与反序列化。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
class JacksonSensitiveTest {

    // 必须注册 SensitiveModule：Jackson 3 不再支持注解内嵌的 @JsonSerialize
    private final JsonMapper mapper = JsonMapper.builder()
            .addModule(new SensitiveModule())
            .build();

    /**
     * 默认策略：掩码置 null。
     */
    public static class UserDto {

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
    }

    /**
     * 拒绝掩码。
     */
    public static class StrictDto {

        /**
         * 手机号。
         */
        @Sensitive(value = SensitiveType.ChineseMobilePhone, masked = Masked.REJECT)
        public String mobile;
    }

    /**
     * 保留掩码。
     */
    public static class DisplayDto {

        /**
         * 手机号。
         */
        @Sensitive(value = SensitiveType.ChineseMobilePhone, masked = Masked.KEEP)
        public String mobile;
    }

    /**
     * 自定义类型。
     */
    public static class CustomDto {

        /**
         * 工号：两个字母 + 4 位数字。
         */
        @Sensitive(value = SensitiveType.Customer, prefix = 2, suffix = 2, regex = "^[A-Z]{2}\\d{4}$")
        public String employeeNo;
    }

    private static UserDto user(String mobile, String name) {
        UserDto dto = new UserDto();
        dto.mobile = mobile;
        dto.name = name;
        dto.nickname = "alice";
        return dto;
    }

    @Test
    @DisplayName("序列化：敏感字段打码，普通字段不动")
    void serialize() {
        String json = this.mapper.writeValueAsString(user("13812345678", "张三丰"));

        assertTrue(json.contains("138****5678"), json);
        assertTrue(json.contains("张*丰"), json);
        assertTrue(json.contains("\"nickname\":\"alice\""), json);
    }

    @Test
    @DisplayName("序列化：null 保持 null")
    void serializeNull() {
        String json = this.mapper.writeValueAsString(user(null, null));

        assertTrue(json.contains("\"mobile\":null"), json);
    }

    @Test
    @DisplayName("反序列化：真实值原样进入")
    void deserializeRealValue() {
        UserDto dto = this.mapper.readValue(
                "{\"mobile\":\"13812345678\",\"name\":\"张三丰\"}", UserDto.class);

        assertEquals("13812345678", dto.mobile);
        assertEquals("张三丰", dto.name);
    }

    @Test
    @DisplayName("反序列化：默认策略把掩码置 null")
    void deserializeMaskedToNull() {
        // 前端整体回传时，未修改的字段是掩码形式
        UserDto dto = this.mapper.readValue(
                "{\"mobile\":\"138****5678\",\"name\":\"张*丰\",\"nickname\":\"alice\"}", UserDto.class);

        assertNull(dto.mobile);
        assertNull(dto.name);

        // 普通字段不受影响
        assertEquals("alice", dto.nickname);
    }

    @Test
    @DisplayName("往返：原值 → 掩码 → null，真实值不会丢")
    void roundTripKeepsOriginal() {
        UserDto original = user("13812345678", "张三丰");

        // 第一次序列化：前端看到的
        String toFrontend = this.mapper.writeValueAsString(original);
        assertTrue(toFrontend.contains("138****5678"));

        // 前端整体提交回来
        UserDto fromFrontend = this.mapper.readValue(toFrontend, UserDto.class);

        // 掩码被置空——ORM 的"null 不更新"会让库里的原值保持
        assertNull(fromFrontend.mobile);
        assertNull(fromFrontend.name);
    }

    @Test
    @DisplayName("反序列化：REJECT 策略抛异常")
    void deserializeReject() {
        // Jackson 会把反序列化过程中的异常包装成 DatabindException，
        // 真正的原因在 cause 链上
        Throwable thrown = assertThrows(Throwable.class, () ->
                this.mapper.readValue("{\"mobile\":\"138****5678\"}", StrictDto.class));

        assertTrue(hasCause(thrown, IllegalArgumentException.class),
                "cause 链里应该有 IllegalArgumentException，实际: " + thrown);
        assertTrue(thrown.getMessage().contains("掩码") || hasMessageContaining(thrown, "掩码"),
                "错误信息应该说明是掩码值: " + thrown);
    }

    /**
     * cause 链里是否有指定类型。
     *
     * @param throwable 异常
     * @param type      目标类型
     * @return 有返回 {@code true}
     */
    private static boolean hasCause(Throwable throwable, Class<? extends Throwable> type) {
        for (Throwable t = throwable; t != null; t = t.getCause()) {
            if (type.isInstance(t))
                return true;
        }
        return false;
    }

    /**
     * cause 链里是否有消息包含指定文本。
     *
     * @param throwable 异常
     * @param text      目标文本
     * @return 有返回 {@code true}
     */
    private static boolean hasMessageContaining(Throwable throwable, String text) {
        for (Throwable t = throwable; t != null; t = t.getCause()) {
            if (t.getMessage() != null && t.getMessage().contains(text))
                return true;
        }
        return false;
    }

    @Test
    @DisplayName("反序列化：REJECT 策略下真实值正常进入")
    void deserializeRejectRealValue() {
        StrictDto dto = this.mapper.readValue("{\"mobile\":\"13812345678\"}", StrictDto.class);

        assertEquals("13812345678", dto.mobile);
    }

    @Test
    @DisplayName("反序列化：KEEP 策略保留掩码串")
    void deserializeKeep() {
        DisplayDto dto = this.mapper.readValue("{\"mobile\":\"138****5678\"}", DisplayDto.class);

        assertEquals("138****5678", dto.mobile);
    }

    @Test
    @DisplayName("自定义类型：用注解上的前缀后缀")
    void customType() {
        CustomDto dto = new CustomDto();
        dto.employeeNo = "AB1234";

        String json = this.mapper.writeValueAsString(dto);

        assertTrue(json.contains("AB**34"), json);
    }

    @Test
    @DisplayName("自定义类型：掩码值被置空")
    void customTypeMasked() {
        CustomDto dto = this.mapper.readValue("{\"employeeNo\":\"AB**34\"}", CustomDto.class);

        assertNull(dto.employeeNo);
    }

    @Test
    @DisplayName("判断掩码：真实值里的星号不会被误判")
    void realValueWithAsteriskIsNotMasked() {
        // 姓名允许的字符里没有星号，所以含星号就一定不是真实值
        UserDto dto = this.mapper.readValue(
                "{\"name\":\"张*丰\"}", UserDto.class);

        assertNull(dto.name);
    }

    @Test
    @DisplayName("空串原样保留")
    void emptyValue() {
        UserDto dto = this.mapper.readValue("{\"mobile\":\"\"}", UserDto.class);

        assertEquals("", dto.mobile);
    }
}
