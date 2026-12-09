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
package com.asialjim.sensitive4j.mask;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 脱敏行为。
 *
 * <p>用例按类型分组，每个类型至少覆盖"正常值"与两类边界：
 * 长度刚好用完保留位数、以及根本不合法的输入。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
class SensitiveHandlerTest {

    @Test
    @DisplayName("手机号：保留号段前 3 与后 4")
    void mobilePhone() {
        assertEquals("138****5678", SensitiveHandler.mask(SensitiveType.ChineseMobilePhone, "13812345678"));
    }

    @Test
    @DisplayName("手机号：格式不对原样返回")
    void mobilePhoneInvalid() {
        // 校验不通过时不做任何处理——给错误数据打码只会掩盖问题
        assertEquals("12345", SensitiveHandler.mask(SensitiveType.ChineseMobilePhone, "12345"));
        assertEquals("abcdefghijk", SensitiveHandler.mask(SensitiveType.ChineseMobilePhone, "abcdefghijk"));
    }

    @Test
    @DisplayName("银行卡：星号数量与被遮位数一致")
    void bankCard() {
        // 16 位卡保留前 6 后 4，中间 6 位打码
        assertEquals("622202******1234",
                SensitiveHandler.mask(SensitiveType.BankCard, "6222021234561234"));

        // 19 位卡的星号更多，一眼能看出位数差别
        assertEquals("622202*********0123",
                SensitiveHandler.mask(SensitiveType.BankCard, "6222021234567890123"));
    }

    @Test
    @DisplayName("银行卡：位数不足时正则校验不过，原样返回")
    void bankCardShort() {
        // 10 位不满足 13~19 的正则。校验不通过就不打码——
        // 给错误数据打码只会掩盖问题
        assertEquals("1234567890", SensitiveHandler.mask(SensitiveType.BankCard, "1234567890"));
    }

    @Test
    @DisplayName("长度不足以同时保留前后时全遮")
    void tooShortToKeepBoth() {
        // 7 位要保留前 3 后 4，加起来正好等于长度——没有可遮的部分，全遮
        assertEquals("*******", SensitiveHandler.maskMiddle("1234567", 3, 4));

        // 6 位更短
        assertEquals("******", SensitiveHandler.maskMiddle("123456", 3, 4));
    }

    @Test
    @DisplayName("身份证：保留行政区划前 6 与后 4，出生日期落在掩码区间")
    void idCard() {
        assertEquals("110101********1234",
                SensitiveHandler.mask(SensitiveType.ChineseCitizenIdCard, "110101199001011234"));
    }

    @Test
    @DisplayName("身份证：15 位旧号码同样处理")
    void idCard15() {
        assertEquals("110101*****1123",
                SensitiveHandler.mask(SensitiveType.ChineseCitizenIdCard, "110101900101123"));
    }

    @Test
    @DisplayName("邮箱：域名完整保留")
    void email() {
        assertEquals("zha*****@example.com",
                SensitiveHandler.mask(SensitiveType.EMail, "zhangsan@example.com"));
    }

    @Test
    @DisplayName("邮箱：本地部分短于 4 位时只留首字符")
    void emailShortLocal() {
        assertEquals("a*@x.com", SensitiveHandler.mask(SensitiveType.EMail, "ab@x.com"));
        assertEquals("a@x.com", SensitiveHandler.mask(SensitiveType.EMail, "a@x.com"));
    }

    @Test
    @DisplayName("中文姓名：三字及以上留首尾")
    void chineseName() {
        assertEquals("张*丰", SensitiveHandler.mask(SensitiveType.ChineseName, "张三丰"));
        assertEquals("欧**娜", SensitiveHandler.mask(SensitiveType.ChineseName, "欧阳娜娜"));
    }

    @Test
    @DisplayName("中文姓名：两字只留首字，不能变成全遮")
    void chineseNameTwoChars() {
        // 默认的"首尾各 1"在两字姓名上会退化成 **，等于没展示
        assertEquals("张*", SensitiveHandler.mask(SensitiveType.ChineseName, "张三"));
    }

    @Test
    @DisplayName("中文姓名：含间隔号的少数民族姓名逐段处理")
    void chineseNameWithDot() {
        assertEquals("买*提·提*江", SensitiveHandler.mask(SensitiveType.ChineseName, "买买提·提拉江"));
    }

    @Test
    @DisplayName("英文姓名：保留首尾各 1 字符")
    void englishName() {
        assertEquals("J***********n", SensitiveHandler.mask(SensitiveType.EnglishName, "John Smithson"));
    }

    @Test
    @DisplayName("固定电话：连字符也被打码")
    void tellPhone() {
        assertEquals("010****5678", SensitiveHandler.mask(SensitiveType.ChineseTellPhone, "01012345678"));
    }

    @Test
    @DisplayName("null 与空串原样返回")
    void nullAndEmpty() {
        assertNull(SensitiveHandler.mask(SensitiveType.ChineseMobilePhone, null));
        assertEquals("", SensitiveHandler.mask(SensitiveType.ChineseMobilePhone, ""));
    }

    @Test
    @DisplayName("自定义类型：正则与保留位数由调用方给")
    void customer() {
        String masked = SensitiveHandler.mask("abcdefgh", 2, 2,
                "", false, s -> s.substring(0, 2) + "****" + s.substring(6));

        assertEquals("ab****gh", masked);
    }

    @Test
    @DisplayName("自定义类型：match 为 true 且正则不符时原样返回")
    void customerWithMatch() {
        String masked = SensitiveHandler.mask("abc", 1, 1, "^\\d+$", true,
                s -> s.charAt(0) + "*");

        assertEquals("abc", masked);
    }

    @Test
    @DisplayName("处理器按命名约定自动加载")
    void loadsHandlerByConvention() {
        assertTrue(SensitiveHandler.holder.supports(SensitiveType.ChineseMobilePhone)
                || SensitiveHandler.holder.handlerOf(SensitiveType.ChineseMobilePhone) != null);

        assertEquals(ChineseMobilePhoneSensitiveHandler.class,
                SensitiveHandler.holder.handlerOf(SensitiveType.ChineseMobilePhone).getClass());
    }

    @Test
    @DisplayName("每个内置类型都有处理器")
    void everyTypeHasHandler() {
        for (SensitiveType type : SensitiveType.values()) {
            assertTrue(SensitiveHandler.holder.handlerOf(type) != null,
                    type + " 没有对应处理器");
        }
    }

    @Test
    @DisplayName("类型为 null 时明确报错")
    void nullType() {
        assertThrows(NullPointerException.class,
                () -> SensitiveHandler.mask(null, "13812345678"));
    }
}
