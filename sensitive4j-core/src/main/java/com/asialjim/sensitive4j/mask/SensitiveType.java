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

/**
 * 敏感数据类型。
 *
 * <p>每个类型把三件事绑在一起：<b>合法性正则</b>、<b>保留前几位</b>、<b>保留后几位</b>。
 * 调用方只需要说"这是手机号"，不用重复描述怎么打码。
 *
 * <p>正则在脱敏前用于校验——给一个明显不是手机号的字符串打码，结果既没有展示价值，
 * 也掩盖了数据本身的问题。<b>校验不通过时原样返回</b>，由调用方决定怎么处理。
 *
 * <p>{@link #Customer} 是例外：正则和保留位数由使用方在注解上给，用于业务自定义的
 * 敏感字段。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public enum SensitiveType {

    /**
     * 银行卡号：13~19 位数字且不以 0 开头。
     *
     * <p>保留前 6 位（发卡行识别码）与后 4 位——这个组合足以让人核对"是不是我那张卡"，
     * 又不足以拼出完整卡号。
     */
    BankCard("^[1-9]\\d{12,18}$", 6, 4),

    /**
     * 电子邮箱。
     *
     * <p>保留位数只是兜底，实际掩码由 {@link EMailSensitiveHandler} 按本地部分长度
     * 动态调整，并且<b>保留完整域名</b>——域名不是敏感信息，遮掉反而让人认不出自己的邮箱。
     */
    EMail("^(?i)[a-z0-9!#$%&'*+/=?^_`{|}~-]+(?:\\.[a-z0-9!#$%&'*+/=?^_`{|}~-]+)*@(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\\.)+[a-z0-9](?:[a-z0-9-]*[a-z0-9])?$", 3, 4),

    /**
     * 中国大陆居民身份证号，兼容 15 位与 18 位（含校验位 X）。
     *
     * <p>保留前 6 位（行政区划）与后 4 位。
     */
    ChineseCitizenIdCard("(^[1-9]\\d{5}\\d{2}((0[1-9])|(10|11|12))(([0-2][1-9])|10|20|30|31)\\d{2}[0-9Xx]$)"
            + "|" + "(^[1-9]\\d{5}(18|19|20)\\d{2}((0[1-9])|(1[0-2]))(([0-2][1-9])|10|20|30|31)\\d{3}[0-9Xx]$)", 6, 4),

    /**
     * 中国大陆手机号：11 位，1 开头且第二位 3~9。
     *
     * <p>保留前 3 位（号段）与后 4 位。
     */
    ChineseMobilePhone("^1[3-9]\\d{9}$", 3, 4),

    /**
     * 中国大陆固定电话：可含区号与分机号。
     */
    ChineseTellPhone("^(0\\d{2,3}[-\\s]?)?\\d{7,8}([-\\s]?\\d{1,6})?$", 3, 4),

    /**
     * 中文姓名：允许维吾尔族等含间隔号"·"的姓名。
     *
     * <p>保留首尾各 1 字。两字姓名由 {@link ChineseNameSensitiveHandler} 特判为只留首字——
     * "张三"打码成"张*"而不是"**"，两个字全遮掉等于没展示。
     */
    ChineseName("^[\\u4e00-\\u9fa5]+(·[\\u4e00-\\u9fa5]+)*$", 1, 1),

    /**
     * 英文姓名：允许多段、含撇号与连字符。
     */
    EnglishName("^[A-Za-z][A-Za-z'\\-.]{1,19}(?:\\s+[A-Za-z][A-Za-z'\\-.]{1,19})*$", 1, 1),

    /**
     * 自定义类型。
     *
     * <p>正则与保留位数由使用方在注解上给——业务自己的敏感字段走这一档。
     */
    Customer("^[\\p{L}\\p{N}]*$", 1, 1);

    /**
     * 合法性校验正则。
     */
    private final String regex;

    /**
     * 保留的开头字符数。
     */
    private final int prefix;

    /**
     * 保留的结尾字符数。
     */
    private final int suffix;

    SensitiveType(String regex, int prefix, int suffix) {
        this.regex = regex;
        this.prefix = prefix;
        this.suffix = suffix;
    }

    /**
     * @return 合法性校验正则
     */
    public String regex() {
        return this.regex;
    }

    /**
     * @return 保留的开头字符数
     */
    public int prefix() {
        return this.prefix;
    }

    /**
     * @return 保留的结尾字符数
     */
    public int suffix() {
        return this.suffix;
    }

    /**
     * 是否强制校验正则。
     *
     * <p>{@link #Customer} 不强制——它的正则由使用方给，可能是空串。
     *
     * @return 内置类型返回 {@code true}
     */
    public boolean matchRequired() {
        return this != Customer;
    }
}
