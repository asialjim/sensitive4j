# 脱敏（`mask`）

`com.asialjim.sensitive4j.mask` 负责把明文变成掩码——也就是 `_mask|` 信封的第六段。

---

## 八个内置类型

```java
public enum SensitiveType {
    BankCard             ("^[1-9]\\d{12,18}$",             6, 4),
    EMail                ("^(?i)[a-z0-9...]+@...",         3, 4),
    ChineseCitizenIdCard ("18 位与 15 位身份证正则",         6, 4),
    ChineseMobilePhone   ("^1[3-9]\\d{9}$",                3, 4),
    ChineseTellPhone     ("^(0\\d{2,3}-?)?\\d{7,8}...",     3, 4),
    ChineseName          ("^[\\u4e00-\\u9fa5]+(·...)*$",    1, 1),
    EnglishName          ("^[A-Za-z][A-Za-z'\\-.]{1,}",    1, 1),
    Customer             ("^[\\p{L}\\p{N}]*$",             0, 0),
}
```

枚举构造参数是 `(正则, 左侧保留位数, 右侧保留位数)`。

### 正则的作用

正则**不是用来校验数据合法性**的，而是用来判断"这个值像不像该类型的数据"。

```java
SensitiveHandler.mask(SensitiveType.ChineseMobilePhone, "13812345678");  // 138****5678
SensitiveHandler.mask(SensitiveType.ChineseMobilePhone, "not-a-phone");  // 原样返回
```

值不匹配正则时**原样返回**，不抛异常。理由：脱敏是展示层的事，一条脏数据不该让整个响应失败。

### 各类型的保留策略

| 类型 | 左保留 | 右保留 | 示例 |
|---|---|---|---|
| `ChineseMobilePhone` | 3 | 4 | `138****5678` |
| `ChineseCitizenIdCard` | 6 | 4 | `110101********1234` |
| `BankCard` | 6 | 4 | `622202******1234` |
| `ChineseName` | 1 | 1 | `张*丰` |
| `EnglishName` | 1 | 1 | `J***n` |
| `EMail` | 3 | 4 | 见下 |
| `ChineseTellPhone` | 3 | 4 | `010****5678` |
| `Customer` | — | — | `***`（全遮） |

**为什么银行卡保留前 6 位**：这 6 位是发卡行识别码（BIN），保留它让人能核对"是不是我那张卡"（哪个银行的），又不泄露完整卡号。后 4 位是常见做法（和实体卡打印一致）。

---

## 邮箱的特殊处理

`EMail` 的枚举参数是 `(3, 4)`，但实际掩码由 `EMailSensitiveHandler` 动态计算：

```text
zhangsan@example.com   →  z******n@example.com
ab@example.com         →  a*@example.com
```

两条规则：

1. **保留完整域名**——域名不是敏感信息，遮掉反而让人认不出自己的邮箱
2. **本地部分按长度动态遮**——很短的本地部分（如 `ab`）只遮一个字符，避免遮成空字符串

枚举里的 `(3, 4)` 只是兜底，实际逻辑在处理器里覆盖。

---

## 处理器注册表

```java
public abstract class SensitiveHandler {
    public abstract SensitiveType type();

    // 注册表
    public static final class Holder {
        public void register(SensitiveHandler handler);
        public SensitiveHandler handlerOf(SensitiveType type);
        public boolean supports(SensitiveType type);
    }
}
```

八个实现类：

```text
mask/
├── SensitiveHandler                    抽象基类 + 注册表
├── BankCardSensitiveHandler
├── ChineseCitizenIdCardSensitiveHandler
├── ChineseMobilePhoneSensitiveHandler
├── ChineseNameSensitiveHandler
├── ChineseTellPhoneSensitiveHandler
├── CustomerSensitiveHandler
├── EMailSensitiveHandler
└── EnglishNameSensitiveHandler
```

注册表是 `ConcurrentHashMap`，支持运行期注册自定义处理器。

### 为什么用注册表而不是 switch

```java
// 不这么做
switch (type) {
    case BankCard: return maskBankCard(source);
    case EMail:    return maskEMail(source);
    // 加类型要改这里
}
```

注册表让"新增脱敏类型"不需要改任何已有代码：

```java
SensitiveHandler.holder.register(new MyCustomHandler());
```

---

## 静态 API

```java
// 按类型脱敏
SensitiveHandler.mask(SensitiveType.ChineseMobilePhone, "13812345678");

// 按规则脱敏（standard4j 的 MaskRule）
SensitiveHandler.mask(source, prefix, suffix, maskChar, regex);

// 中间遮挡（最常用）
SensitiveHandler.maskMiddle("13812345678", 3, 4);      // 138****5678
```

`maskMiddle` 是 `public` 而不是 `protected`——曾经写成 `protected` 然后加了 `public` 重载，结果递归调用自己，栈溢出。

---

## 自定义脱敏类型

### 方式一：用 `Customer` 类型 + 注解参数

```java
public class MyDto {
    @Sensitive(value = SensitiveType.Customer, prefix = 2, suffix = 2)
    private String orderNo;           // AB12345678YZ → AB********YZ
}
```

不需要写处理器，注解参数直接控制。

### 方式二：实现 `SensitiveHandler`

```java
public class OrderNoHandler extends SensitiveHandler {
    @Override
    public SensitiveType type() {
        return SensitiveType.Customer;
    }

    @Override
    public String apply(String source) {
        // 自定义逻辑：去掉中间的字母，只留数字
        // ...
    }
}

SensitiveHandler.holder.register(new OrderNoHandler());
```

适合逻辑复杂、无法用"左右保留位数"表达的情况。

---

## 与 `standard4j` 的关系

`standard4j` 定义了 `MaskRule` 接口和 `CommonMaskRule` 枚举：

```java
public interface MaskRule extends Code {
    int sensitiveLeft();
    int sensitiveRight();
    default char maskChar() { return '*'; }
    default String maskedValue(String rawValue) { ... }
}
```

两套并存的原因：

| | `standard4j.MaskRule` | `sensitive4j.SensitiveType` |
|---|---|---|
| 依赖 | 零依赖 | 无框架依赖，但属于 sensitive4j |
| 用途 | 声明"这条数据怎么遮" | 声明"这条数据是什么类型" |
| 带正则 | 否 | 是（用于识别数据形态） |
| 被谁用 | 任何项目 | Jackson / MyBatis 注解 |

`sensitive4j` 的 `SensitiveType` 更具体——它既知道保留位数，也知道该类型的正则特征。

`IdCardType` 是唯一同时实现两者的（在 `standard4j.human` 包）。

---

## 相关文档

- [ENCRYPTION.md](ENCRYPTION.md) — 掩码段在信封里的位置
- [standard4j 的 SENSITIVE.md](../../standard4j/docs/SENSITIVE.md) — `MaskRule` 契约
- [DESIGN.md](DESIGN.md) — 为什么不匹配时原样返回
