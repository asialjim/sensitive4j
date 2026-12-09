# @asialjim/sensitive4j

渲染 [sensitive4j](../) 返回的敏感数据信封。零依赖。

**只做字符串切分，不解密。** 前端没有密钥，也不该有。

## 信封

```text
_mask|MODERN|bm9uY2U|Y2lwaGVy|bWFj|138****5678
 └┬─┘ └──┬─┘ └──┬──┘ └──┬───┘ └─┬─┘ └────┬────┘
 前缀  模式   nonce   密文    mac     掩码
```

前四段是密文，**最后一段是掩码**。前端只读最后一段用于展示，提交时**原样回传整个信封**。

## 各环境文档

| 环境 | 文档 | 入口 |
|---|---|---|
| 原生 JS / Node | [docs/vanilla.md](docs/vanilla.md) | `@asialjim/sensitive4j` |
| Vue 2 / Vue 3 | [docs/vue.md](docs/vue.md) | `@asialjim/sensitive4j/vue` |
| React | [docs/react.md](docs/react.md) | `@asialjim/sensitive4j/react` |
| 微信小程序 | [docs/wx-applet.md](docs/wx-applet.md) | `sensitive.wxs` |

## 安装

```bash
npm install @asialjim/sensitive4j
```

`react` / `vue` 是**可选**的 peer dependency——装哪个框架都行，不装也能用核心功能。

## 核心 API

全部环境共用，只是调用方式不同。

| 函数 | 环境 | 说明 |
|---|---|---|
| `mask(value)` | 全部 | 信封 → 掩码；非信封原样返回 |
| `isEnvelope(value)` | 全部 | 是否是合法信封 |
| `maskDeep(data, depth?)` | 全部 | 递归处理对象，**返回副本**。只用于展示 |
| `countEnvelopes(data)` | 全部 | 统计信封数量，开发期自检 |
| `bindTemplates(el, scope, opts?)` | 浏览器 | `{{ }}` 模板渲染 |
| `maskedField(input, envelope)` | 浏览器 | 单个输入框的双向绑定 |
| `maskedFields(container, source)` | 浏览器 | 按 `data-sensitive` 批量绑定 |
| `maskedPayload(source, fields)` | 浏览器 | 合并成可提交对象 |

```js
import { mask } from '@asialjim/sensitive4j';

mask('_mask|MODERN|...|138****5678');   // '138****5678'
mask('13812345678');                     // 非信封原样返回
mask(null);                              // null
```

`mask` 可以直接套在任何字段上，不用先判断类型。

## 提交时必须用原始对象

**这是最容易踩的坑，所有环境通用。**

```js
const form = response.data;              // ✓ 信封完整
form.nickname = 'newname';
await fetch('/api/user/1', { body: JSON.stringify(form) });
```

```js
await fetch('/api/user/1', {
  body: JSON.stringify(maskDeep(response.data))   // ✗ 信封被掩码替代
});
```

后端收到 `138****5678` 只会当成"用户没改这个字段"，库里原值不变。数据不会坏，但**敏感字段永远更新不了**。

`maskDeep` 返回的是副本，原对象不变，所以展示和提交可以同时用同一个 `response.data`。

各环境下的具体写法见对应文档。

## 开发期自检

```js
import { countEnvelopes } from '@asialjim/sensitive4j';

// 接口返回里只有标了 @Sensitive 的字段该是信封
console.log('信封数量:', countEnvelopes(response.data));
```

数量对不上说明后端漏配了注解，或者多了不该有的。

## 为什么前端不解密

解密需要密钥，而密钥一旦到了浏览器就等于公开——开发者工具里能看到一切。

需要看原文的场景（客服核实、日志检索）都在服务端完成：

```text
业务应用     → 生成信封（有密钥）
浏览器       → 只展示掩码（无密钥）
日志平台     → 存储检索（无密钥）
日志检索方   → 提供解码接口（有密钥，独立服务）
```

## 许可证

Apache-2.0
