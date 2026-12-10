# Spring Boot 集成（`sensitive4j-spring`）

三个自动配置类把前面四个模块连起来。不用 Spring 时也可以手工装配——`core` / `jackson` / `mybatis` 都不依赖 Spring。

---

## 自动配置

```text
SensitiveAutoConfiguration            密钥 → EncryptionContext → StoreCipher → SensitiveLog.init
SensitiveJacksonAutoConfiguration     SensitiveModule Bean
SensitiveMybatisAutoConfiguration     注册 StoreEncryptInterceptor
```

### `SensitiveAutoConfiguration`

负责三件事：

1. 从配置读密钥，构建 `SecretKeyRepository`
2. 用密钥建 `EncryptionContext` 和 `StoreCipher`
3. 调 `SensitiveLog.init(context)`，让日志也走加密路径

**密钥缺失时启动失败**——不提供默认密钥。

### `SensitiveJacksonAutoConfiguration`

```java
@Bean
SensitiveModule sensitiveModule(ObjectProvider<EncryptionContext> contextProvider) {
    EncryptionContext ctx = contextProvider.getIfAvailable();
    return ctx == null ? new SensitiveModule() : new SensitiveModule(ctx);
}
```

用 `ObjectProvider` 而不是 `@Autowired(required = false)` 或 `@ConditionalOnBean`：

- `@ConditionalOnBean` 在非 Boot 模块里不可用（用户明确反对）
- `ObjectProvider.getIfAvailable()` 语义清晰，且支持延迟解析

`EncryptionContext` 不存在时，`SensitiveModule` 只做脱敏不做加密。

### `SensitiveMybatisAutoConfiguration`

```java
@Bean
@ConditionalOnBean(StoreCipher.class)
StoreEncryptInterceptor storeEncryptInterceptor(StoreCipher cipher) { ... }
```

只有配了存储加密才注册拦截器。没配 `StoreCipher` 的项目不会因为引了 `sensitive4j-spring` 就多出一个拦截器。

---

## 配置

```yaml
sensitive:
  encrypt:
    mode: MODERN                          # MODERN | GM
    blind-index-granularity: BIGRAM       # UNIGRAM | BIGRAM | TRIGRAM
    token-length: 8                       # 盲索引 token 长度
    keys:
      - mode: MODERN
        enc-key: <Base64 编码的 32 字节>
      # GM 模式还要 mac-key（HmacSM3 用独立密钥）
      - mode: GM
        enc-key: <Base64 编码的 32 字节>
        mac-key: <Base64 编码的 32 字节>
```

### `keys` 为什么是列表

支持**密钥轮换**：列表里可以有多个密钥，按 `mode` 匹配。

- 加密时用列表里第一个匹配 `mode` 的
- 解密时按信封里记录的 `mode` 找到对应密钥

这样换密钥时可以同时配新旧两把，旧数据仍能解，新数据用新密钥。

### `enc-key` 与 `mac-key`

| 字段 | 用于 | 缺省时 |
|---|---|---|
| `enc-key` | 对称加密（ChaCha20 / SM4） | **启动失败** |
| `mac-key` | MAC 计算（HmacSM3） | MODERN 模式不需要；GM 模式缺了就**启动失败** |

MODERN 模式把 MAC 和加密合在 ChaCha20 里，所以只需要 `enc-key`。GM 模式的 SM4-CBC 和 HmacSM3 是两套算法，各自需要密钥。

**32 字节**，Base64 编码后配置。

生成方式：

```bash
head -c 32 /dev/urandom | base64        # enc-key
head -c 32 /dev/urandom | base64        # mac-key（仅 GM 需要）
```

长度不是 32 会在启动期抛异常。

---

## 需要你提供：`SecretKeyRepository`

`sensitive4j-spring` 提供了 `ConfiguredKeyRepository`（从配置读密钥），但**密钥的真实来源是你的决定**。

生产环境应该实现自己的 `SecretKeyRepository`：

```java
@Component
public class KmsKeyRepository implements SecretKeyRepository {
    @Override
    public KeyTriple keyOf(AlgorithmMode mode) {
        // 从 KMS / Vault / 环境变量读取
        // 不要硬编码，不要提交到仓库
    }
}
```

### 为什么库不管密钥来源

密钥从哪来是**部署决策**：

- 环境变量（简单，但容器里可能泄露）
- KMS / Vault（安全，但引入外部依赖）
- 配置文件（方便，但会进 git）
- 硬件模块（最安全，但成本高）

`sensitive4j` 不替你做这个选择。

---

## 手工装配（不用 Spring）

```java
// 1. 密钥
SecretKeyRepository keyRepo = mode -> new KeyTriple(
    masterKey, valueKey, sivKey, indexKey);

// 2. 加密上下文
EncryptionContext context = new EncryptionContext(keyRepo, mode);

// 3. 存储加密
StoreCipher storeCipher = new StoreEncryptor(new StoreKeyRepository(keyRepo, mode));

// 4. Jackson
ObjectMapper mapper = JsonMapper.builder()
    .addModule(new SensitiveModule(context))
    .build();

// 5. 日志
SensitiveLog.init(context);

// 6. MyBatis 拦截器
SqlSessionFactory factory = new SqlSessionFactoryBuilder()
    .build(configuration);
configuration.addInterceptor(new StoreEncryptInterceptor(storeCipher));
```

见 [demo4j 的 `MyBatisConfig`](../../demo4j/sensitive4j-demo/src/main/java/com/asialjim/demo4j/sensitive4j/MyBatisConfig.java) ——完整的手工装配示例。

---

## 与其他配置的配合

### MyBatis

用 `mybatis-spring-boot-starter` 时，`SensitiveMybatisAutoConfiguration` 自动生效。

用**手工装配**（如 demo4j，因为 `mybatis-spring-boot-starter` 还没有适配 Spring Boot 4 的版本）时，要自己把拦截器挂上：

```java
factory.setPlugins(interceptors);      // 注入 Interceptor[]
```

漏了这一步，加密完全不生效——而且**不会报错**，只是数据以明文入库。

### Jackson

`SensitiveModule` 注册到 Spring 的 `ObjectMapper` 后，所有 `@RestController` 的返回值自动脱敏。

如果项目里有多套 `ObjectMapper`（Web 层、Redis、第三方对接），只有注册了 `SensitiveModule` 的会脱敏。

### 日志

`SensitiveLog.init` 是**静态状态**，必须在应用启动早期调用。`SensitiveAutoConfiguration` 用 `@PostConstruct` 保证这一点。

---

## 相关文档

- [ARCHITECTURE.md](ARCHITECTURE.md) — 模块结构
- [ENCRYPTION.md](ENCRYPTION.md) — `EncryptionContext` 与密钥派生
- [STORAGE.md](STORAGE.md) — `StoreCipher` 与拦截器
- [LOGGING.md](LOGGING.md) — `SensitiveLog.init`
