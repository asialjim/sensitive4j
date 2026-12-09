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
 * 身份证号。
 *
 * <p>默认行为：保留前 6 位（行政区划）与后 4 位。
 *
 * <p>18 位身份证的第 7~14 位是出生日期，正好落在掩码区间内——这是有意的，
 * 生日属于个人信息，不该出现在日志和接口回显里。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public class ChineseCitizenIdCardSensitiveHandler extends SensitiveHandler {

    @Override
    public SensitiveType type() {
        return SensitiveType.ChineseCitizenIdCard;
    }
}
