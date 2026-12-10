# 日志脱敏（`log`）

日志平台是最大的泄露源——业务数据被 `log.debug` 打印、被日志采集送到第三方、被长期保存。`sensitive4j-log` 让打印出来的就已经是信封。

---

## 为什么日志要打信封而不是掩码

常见做法是"日志里只打掩码"：

```text
创建用户: {"mobile":"138****5678"}
```

**问题**：排查问题时搜不到具体记录。用户投诉"我的手机号有问题"，运维拿着 `138****5678` 无法在日志里定位到底是哪个请求。

`sensitive4j-log` 打**完整信封**：

```text
创建用户: {"mobile":"_mask|MODERN|M5W6iKQeE4Ds1laX|...|138****5678"}
```

信封里有密文和掩码。**日志平台存、检索，但不持有密钥**，所以：

- 攻击者拿到日志 → 解不开
- 运维需要还原 → 走独立的解码服务（有密钥）
- 安全强度取决于密钥保护，不需要额外配置开关

---

## `SensitiveLog`

```java
public class SensitiveLog {
    private static volatile JsonMapper mapper = JsonMapper.builder()...build();

    public static void init(EncryptionContext encryptionContext);
    public static String fmt(String message, Object... args);
}
```

### 用法

```java
import static com.asialjim.sensitive4j.log.SensitiveLog.fmt;

log.debug(fmt("创建用户: {}", user));
```

不用改日志框架，只是把参数先过一次 `fmt`。

### `fmt` 做了什么

```java
public static String fmt(String message, Object... args) {
    // 逐个参数判断：
    //   - 基本类型、String → 原样保留
    //   - 其它对象 → 用带 SensitiveModule 的 JsonMapper 序列化
}
```

`isPlain(Object)` 判断"这个参数要不要处理"：

```java
private static boolean isPlain(Object arg) {
    // String、数字、布尔、null → 原样
    // 其它 → 序列化
}
```

`String` 原样保留是因为：

- 性能——大部分日志参数是字符串
- 语义——`log.debug("id={}", id)` 里的 `id` 不该被 JSON 化

如果参数本身是敏感字符串（比如直接传手机号），应该在业务代码里先脱敏，或者包一层 DTO。

### 静态 mapper 的初始化

```java
private static volatile JsonMapper mapper = JsonMapper.builder()...build();

public static void init(EncryptionContext encryptionContext) {
    // 用传入的 context 重建 mapper（带加密能力的 SensitiveModule）
}
```

`volatile` 保证多线程可见性。`init` 由 `SensitiveAutoConfiguration` 在启动时调用。

如果没调 `init`，`fmt` 用的是"只有脱敏没有加密"的 mapper——输出的是纯掩码，不是信封。

---

## Logback 集成

```xml
<configuration>
    <conversionRule conversionWord="sensitiveMsg"
                    converterClass="com.asialjim.sensitive4j.logback.SensitiveMessageConverter" />

    <appender name="CONSOLE" class="ch.qos.logback.core.ConsoleAppender">
        <encoder>
            <pattern>%d{HH:mm:ss} %-5level %sensitiveMsg%n</pattern>
            <!--                              ↑ 用 sensitiveMsg 替代 %msg -->
        </encoder>
    </appender>
</configuration>
```

`SensitiveMessageConverter` 继承 Logback 的 `MessageConverter`：

```java
public class SensitiveMessageConverter extends MessageConverter {
    @Override
    public String convert(ILoggingEvent event) {
        // 取原始 message + 参数，走 SensitiveLog.fmt
    }
}
```

### 为什么不用自动注册

Logback 1.5.x 移除了 `ch.qos.logback.core.spi.Configurator` 接口，无法自动注册 converter。只能靠 `conversionRule` 显式声明。

这是 Logback 的变动，不是 `sensitive4j` 的设计选择。

---

## 只支持 Logback

`sensitive4j-log` 只提供 Logback 的 `MessageConverter`。

Log4j2、JUL 需要自己实现 `fmt` 调用——`SensitiveLog.fmt` 本身是框架无关的，只是没有现成的 converter。

---

## 日志内容的取舍

### 打什么

```java
// 好：结构化对象，自动脱敏
log.debug(fmt("创建用户: {}", user));

// 差：手动拼字符串，脱敏管不到
log.debug("创建用户: mobile=" + user.getMobile());
```

字符串拼接后，`sensitive4j` 已经看不到参数的原始类型，无法识别 `@Sensitive` 注解。

### 不打什么

密码、密钥、token **永远不打**，即使加密后也不打——这类数据没有排查价值，只有泄露风险。

```java
// 错误
log.debug(fmt("登录: {}", loginDto));    // loginDto 里有 password 字段

// 正确
log.debug("登录尝试: username={}", loginDto.getUsername());
```

`@Sensitive` 能处理的是"需要展示但不该完整展示"的数据（手机号、身份证）。密码属于"完全不该展示"，应该在 DTO 层用 `@JsonIgnore` 或 `@Masked(REJECT)` 排除。

---

## 完整流程

```text
log.debug(fmt("创建用户: {}", user))
        │
        ▼
SensitiveLog.fmt
        │  user 不是 String/数字 → 走 mapper
        ▼
JsonMapper（带 SensitiveModule + EncryptionContext）
        │  识别 @Sensitive 字段
        ▼
EncryptionContext.encrypt(plain, maskType)
        │
        ▼
{"mobile":"_mask|MODERN|...|138****5678","name":"_mask|...|张*丰"}
        │
        ▼
Logback appender → 日志文件 → 日志平台
```

日志平台拿到的全是信封，解不开。

---

## 相关文档

- [ENCRYPTION.md](ENCRYPTION.md) — 信封结构
- [SPRING.md](SPRING.md) — `SensitiveAutoConfiguration` 如何调 `init`
- [DESIGN.md](DESIGN.md) — 为什么日志打信封而不是掩码
