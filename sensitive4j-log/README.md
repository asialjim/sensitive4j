# sensitive4j-log

日志脱敏。

```java
log.info(SensitiveLog.fmt("user login: {}", user));
```

日志里输出的是 `_mask` 信封而不是明文：

```text
user login: {"mobile":"_mask|MODERN|...|138****5678","nickname":"alice"}
```

## 为什么输出信封而不是纯掩码

日志的价值就是排查。掩码 `138****5678` 搜不到具体记录——想找"这个手机号的所有请求"就无从下手。

信封里带着密文，日志检索方可以用密钥还原原文。**日志平台不持有密钥**，解码是检索方自己实现的接口。

安全强度取决于密钥保护，不取决于日志格式：攻击者拿到日志解不开，要解密得先攻破应用。

## 启用可还原

```java
SensitiveLog.init(encryptionContext);
```

启动时调一次。`sensitive4j-spring` 会自动调。不调时降级为纯掩码。

## logback `%msg` 自动处理

```xml
<conversionRule conversionWord="msg"
                converterClass="com.asialjim.sensitive4j.logback.SensitiveMessageConverter"/>
```

之后普通的 `log.info("user {}", user)` 也会脱敏。

**只对 logback 有效**。换 log4j2 或 JUL 就得用 `SensitiveLog.fmt(...)` 显式包裹。

## 处理规则

| 参数类型 | 处理 |
|---|---|
| `String` / 数字 / 布尔 / 枚举 / `Class` | 原样，不做 JSON 化 |
| 其他对象 | 序列化成脱敏后的 JSON |
| 序列化失败 | `[unserializable: 类名]`，不抛异常 |

日志失败不能把业务搞挂。

## 依赖

```xml
<dependency>
    <groupId>com.asialjim.sensitive4j</groupId>
    <artifactId>sensitive4j-log</artifactId>
</dependency>
```

logback 为 `provided`。
