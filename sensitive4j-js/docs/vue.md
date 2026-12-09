# Vue 2 / Vue 3

## 安装

```bash
npm install @asialjim/sensitive4j
```

`vue` 是可选 peer dependency，`>=2` 都支持。

## Vue 3

### 插件注册（推荐）

```js
import { createApp } from 'vue';
import { SensitivePlugin } from '@asialjim/sensitive4j/vue';
import App from './App.vue';

createApp(App)
  .use(SensitivePlugin)
  .mount('#app');
```

模板里直接用 `$mask`：

```vue
<template>
  <div>
    <p>手机号：{{ $mask(user.mobile) }}</p>
    <p>身份证：{{ $mask(user.idCard) }}</p>
  </div>
</template>

<script setup>
defineProps({ user: Object });
</script>
```

### 组合式 API

```vue
<template>
  <p>{{ maskedMobile }}</p>
</template>

<script setup>
import { computed } from 'vue';
import { useSensitive } from '@asialjim/sensitive4j/vue';

const props = defineProps({ user: Object });
const { mask } = useSensitive();

const maskedMobile = computed(() => mask(props.user.mobile));
</script>
```

### 整个对象渲染

```vue
<template>
  <ul>
    <li v-for="item in displayList" :key="item.id">
      {{ item.name }} — {{ item.mobile }}
    </li>
  </ul>
</template>

<script setup>
import { computed } from 'vue';
import { useSensitive } from '@asialjim/sensitive4j/vue';

const props = defineProps({ list: Array });
const { maskDeep } = useSensitive();

// 只用于展示，不要拿它提交
const displayList = computed(() => maskDeep(props.list));
</script>
```

## Vue 2

### 全局过滤器

```js
import Vue from 'vue';
import { installVue2 } from '@asialjim/sensitive4j/vue';

installVue2(Vue);        // 注册 mask 过滤器

new Vue({ render: h => h(App) }).$mount('#app');
```

模板：

```vue
<template>
  <div>
    <p>手机号：{{ user.mobile | mask }}</p>
  </div>
</template>
```

### 组件级注册

不想装全局时：

```vue
<template>
  <p>{{ user.mobile | mask }}</p>
</template>

<script>
import { mask } from '@asialjim/sensitive4j';

export default {
  props: { user: Object },
  filters: { mask }
};
</script>
```

### Vue 2 的组合式（@vue/composition-api）

```js
import { useSensitive } from '@asialjim/sensitive4j/vue';

export default {
  setup(props) {
    const { mask } = useSensitive();
    return { mask };
  }
};
```

## 传错版本会立刻报错

```js
import Vue from 'vue';                          // Vue 3
import { installVue2 } from '@asialjim/sensitive4j/vue';

installVue2(Vue);
// Error: installVue2 需要 Vue 2 的构造函数，Vue 3 请用 SensitivePlugin
```

不靠 `Vue.version` 字符串猜——显式调用对应的方法，错误在启动时暴露而不是等到模板渲染。

## 表单：编辑页的标准写法

输入框显示掩码，提交时必须是原始信封。用两个 `computed` 就够了。

```vue
<template>
  <form @submit.prevent="onSubmit">
    <label>
      手机号
      <input v-model="mobileInput" />
    </label>
    <label>
      昵称
      <input v-model="nickname" />
    </label>
    <button type="submit">保存</button>
  </form>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue';
import { useSensitive } from '@asialjim/sensitive4j/vue';

const { mask } = useSensitive();

const original = ref(null);        // 后端原样响应，提交时用
const mobileInput = ref('');       // 输入框里的值
const nickname = ref('');

// 展示值：信封 → 掩码
const mobileDisplay = computed(() => mask(original.value?.mobile));

// 提交值：没改返回信封，改了返回新值
const mobilePayload = computed(() =>
  mobileInput.value === mobileDisplay.value
    ? original.value?.mobile
    : mobileInput.value
);

onMounted(async () => {
  original.value = (await fetch('/api/user/1').then(r => r.json())).data;
  mobileInput.value = mobileDisplay.value;
});

async function onSubmit() {
  const payload = {
    ...original.value,
    mobile: mobilePayload.value,
    nickname: nickname.value
  };

  await fetch('/api/user/1', {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload)
  });
}
</script>
```

`mobilePayload` 是关键：

| `mobileInput` | `mobilePayload` | 后端行为 |
|---|---|---|
| 等于掩码（没改） | 原始信封 | 解密还原，字段不变 |
| 不等于掩码（改了） | 用户输入的新值 | 按新值更新 |

判断依据是 `mobileDisplay` 而不是硬编码的字符串——后端换了掩码规则（比如改成保留前 4 位）也不用改前端。

### 为什么不直接把 `maskDeep` 的结果绑定到表单

```js
const form = reactive(maskDeep(response.data));   // ✗
```

提交时 `form` 里的信封全被掩码替代了，后端只会当成"用户没改"——敏感字段永远更新不了。

## 列表页：直接用 maskDeep

列表不需要回传，可以放心用：

```vue
<template>
  <table>
    <tr v-for="row in displayRows" :key="row.id">
      <td>{{ row.name }}</td>
      <td>{{ row.mobile }}</td>
    </tr>
  </table>
</template>

<script setup>
import { computed } from 'vue';
import { useSensitive } from '@asialjim/sensitive4j/vue';

const props = defineProps({ rows: Array });
const { maskDeep } = useSensitive();

const displayRows = computed(() => maskDeep(props.rows));
</script>
```
