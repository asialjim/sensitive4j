# 微信小程序

## 为什么需要单独一份实现

WXS 是微信自有的脚本语言：

- **不支持 `import` / `export`**，不能用 npm 模块
- **WXML 里不能调用页面 JS 的方法**——只有 WXS 能在模板求值时执行
- 不支持正则字面量、`try/catch`、大部分 ES6 特性

所以 `sensitive4j` 提供一份独立的 `.wxs`，逻辑与 JS 核心一致（测试里有逐样本比对）。

## 拷贝文件

WXS 不能从 `node_modules` 直接引用，需要拷到小程序目录里：

```bash
cp node_modules/@asialjim/sensitive4j/src/adapters/sensitive.wxs miniprogram/utils/
```

各家的目录约定不同，放在 `utils/` 或 `wxs/` 都行——只要 WXML 里的 `src` 路径对得上。

## 基本用法

```xml
<!-- pages/user/index.wxml -->
<wxs module="sensitive" src="/utils/sensitive.wxs" />

<view>
  <text>手机号：{{ sensitive.mask(user.mobile) }}</text>
  <text>身份证：{{ sensitive.mask(user.idCard) }}</text>
</view>
```

`module` 的名字随便取，但整个页面内要一致。

## 判断是不是信封

```xml
<wxs module="sensitive" src="/utils/sensitive.wxs" />

<view wx:if="{{ sensitive.isEnvelope(user.mobile) }}">
  {{ sensitive.mask(user.mobile) }}
</view>
<view wx:else>
  {{ user.mobile }}
</view>
```

## 页面级局部引入

每个用到的地方都要写一行 `<wxs>`。这是 WXS 的限制——它没有全局注册机制。

```xml
<!-- pages/order/detail.wxml -->
<wxs module="sensitive" src="/utils/sensitive.wxs" />
```

## 封装成自定义组件

多个页面用到时，封装成组件比每页写 `<wxs>` 干净：

```xml
<!-- components/sensitive-text/index.wxml -->
<wxs module="sensitive" src="/utils/sensitive.wxs" />

<text class="{{ className }}">{{ sensitive.mask(value) }}</text>
```

```js
// components/sensitive-text/index.js
Component({
  properties: {
    value: { type: null },
    className: { type: String, value: '' }
  }
});
```

```json
// components/sensitive-text/index.json
{
  "component": true
}
```

用：

```json
// pages/user/index.json
{
  "usingComponents": {
    "sensitive-text": "/components/sensitive-text/index"
  }
}
```

```xml
<sensitive-text value="{{ user.mobile }}" />
```

## WXS 只在模板求值时执行

这是最容易踩的地方：

```js
// ❌ 页面 JS 里没有 mask 函数
Page({
  onLoad() {
    console.log(this.mask(user.mobile));   // undefined
  }
});
```

```xml
<!-- ✓ 只能在 WXML 里用 -->
<view>{{ sensitive.mask(user.mobile) }}</view>
```

页面 JS 里需要掩码时，从核心包拿（如果项目支持 npm）：

```js
// 小程序支持 npm（需要构建）
const { mask } = require('@asialjim/sensitive4j');

Page({
  onLoad() {
    const masked = mask(this.data.user.mobile);
    this.setData({ maskedMobile: masked });
  }
});
```

或者把 WXS 的逻辑复制一份到 JS 里——总共十几行。

## 表单提交

小程序的表单提交同样要保留原始信封。

**和 Vue / React 的区别**：小程序没有 `computed`，也没有能自动派生的响应式系统。
"改没改"只能手动比较——但可以把比较封成一个方法，避免每个字段重复写。

下面是完整的页面写法：

```js
Page({
  data: {
    user: null,           // 原始响应，提交时用
    form: { mobile: '' }  // 展示与编辑
  },

  onLoad() {
    wx.request({
      url: 'https://api.example.com/user/1',
      success: res => {
        const user = res.data.data;
        this.setData({
          user,
          form: { mobile: this.maskForDisplay(user.mobile) }
        });
      }
    });
  },

  /**
   * 与 WXS 里的 mask 相同：取第六段
   */
  maskForDisplay(value) {
    if (typeof value !== 'string')
      return value;

    const parts = value.split('|');
    return parts.length === 6 && parts[0] === '_mask' ? parts[5] : value;
  },

  onSubmit() {
    const { user, form } = this.data;
    const payload = { ...user };

    // 只有真正改了才覆盖；没改就保持信封，后端能还原
    if (form.mobile !== this.maskForDisplay(user.mobile))
      payload.mobile = form.mobile;

    wx.request({
      url: 'https://api.example.com/user/1',
      method: 'PUT',
      data: payload
    });
  }
});
```

## 与其他环境的对照

同样的"没改就保持信封"逻辑，三种环境的写法：

| 环境 | 方案 | 位置 |
|---|---|---|
| Vue | `computed` 派生 `mobilePayload` | [vue.md](vue.md) |
| React | `useMemo` 派生 `mobilePayload` | [react.md](react.md) |
| 原生 JS | `maskedField(input, envelope)` | [vanilla.md](vanilla.md) |
| 小程序 | 手动比较（无 computed） | 本节 |

小程序缺的是"派生状态"这个能力，所以比较必须写在提交逻辑里。字段多时把它抽成一个函数：

```js
/**
 * 只有真正改了才覆盖，否则保持原始信封
 */
pick(originals, inputs) {
  const payload = { ...originals };

  for (const key of Object.keys(inputs)) {
    if (inputs[key] !== this.maskForDisplay(originals[key]))
      payload[key] = inputs[key];
  }

  return payload;
}
```

## 已知限制

| 限制 | 说明 |
|---|---|
| 没有 `maskDeep` | WXS 不支持递归任意深度的对象，只能逐字段处理 |
| 没有 `countEnvelopes` | 同上，自检只能在页面 JS 里做 |
| 每页要写 `<wxs>` | 没有全局注册机制，封装成组件可以缓解 |
| 不能从 npm 直接引用 | 必须拷贝文件 |

前两条是 WXS 的语言限制，不是实现取舍。真需要的话在页面 JS 里用 npm 包，WXS 只负责模板渲染。

## 与 JS 核心的一致性

测试里逐样本比对两个实现的输出：

```js
const samples = [
  '_mask|MODERN|a|b|c|138****5678',
  '_mask|GM|a|b|c|1101**********1234',
  '_mask|MODERN|a|b|c|',
  '13812345678',
  '',
  '_st:abc'
];

for (const sample of samples)
  assert.equal(wxs.mask(sample), mask(sample), '不一致: ' + sample);
```

改任何一边的解析逻辑，另一边不改就会挂测试。
