# sensitive4j-spring

自动装配与配置绑定。

```xml
<dependency>
    <groupId>com.asialjim.sensitive4j</groupId>
    <artifactId>sensitive4j-spring</artifactId>
</dependency>
```

## 配置

```yaml
sensitive:
  encrypt:
    mode: MODERN                       # MODERN / GM
    keys:
      - mode: MODERN
        enc-key: ${SENSITIVE_ENC_KEY}  # Base64
      - mode: GM                       # 可同时配多个模式
        enc-key: ${SENSITIVE_GM_ENC_KEY}
        mac-key: ${SENSITIVE_GM_MAC_KEY}
    blind-index-granularity: BIGRAM
    token-length: 8
```

**`enc-key` 和 `mac-key` 都不设默认值**。缺失时启动失败——一个"加密了但密钥是默认值"的系统，比不加密更危险。

可以配多个模式的密钥：从国密切到现代算法时，历史数据仍是 GM 加密的，需要 GM 密钥才能读。

## 装配了什么

| Bean | 条件 |
|---|---|
| `SecretKeyRepository` | 配了 `sensitive.encrypt.keys[0].enc-key` |
| `EncryptionContext` | 同上 |
| `StoreKeyRepository` | 同上 |
| `StoreCipher` | 同上 |
| `SensitiveModule` | 总是（Jackson 在 classpath 时） |
| `StoreEncryptInterceptor` | `StoreCipher` 存在且 MyBatis 在 classpath 时 |

**没配密钥时加密组件全部缺席，但脱敏照常工作**——`@Sensitive` 不需要密钥，降级为单向打码。

同时会调 `SensitiveLog.init(context)`，让日志输出可还原的信封。

## 覆盖默认实现

接 KMS 或 Vault 时自己声明 `SecretKeyRepository`：

```java
@Bean
public SecretKeyRepository secretKeyRepository(KmsClient kms) {
    return mode -> {
        SecretKey enc = kms.fetch(mode.name() + ":enc");
        SecretKey mac = mode.needsMacKey() ? kms.fetch(mode.name() + ":mac") : null;
        return new SecretKeyRepository.KeyTriple(enc, mac);
    };
}
```

## `SensitiveModule` 必须注册

Jackson 3 移除了 `@JacksonAnnotationsInside`，`@Sensitive` 的生效**完全依赖** `SensitiveModule`。忘了注册的后果是 JSON 里全是明文，**不报任何错**。

starter 里自动注册，这就是 `sensitive4j-spring` 存在的第一个理由。

## 依赖

`sensitive4j-jackson` 必需；`sensitive4j-mybatis` 是 `optional`——只用 JSON 脱敏的项目不需要 MyBatis。
