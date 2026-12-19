<template>
  <div class="nf">
    <div class="nf-code">404</div>
    <h2>这个页面走丢了</h2>
    <p>你访问的地址不存在或已被移除。</p>
    <el-button type="primary" size="large" round @click="$router.replace('/')">返回首页</el-button>
  </div>
</template>

<style scoped>
.nf {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  background: var(--bg);
  text-align: center;
  padding: 24px;
}
.nf-code {
  font-size: 86px;
  font-weight: 900;
  line-height: 1;
  background: linear-gradient(135deg, #4f46e5, #a855f7);
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
}
.nf p {
  color: var(--muted);
  margin-bottom: 14px;
}
</style>
