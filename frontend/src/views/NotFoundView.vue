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
  background: transparent;
  text-align: center;
  padding: 24px;
}
.nf-code {
  font-size: 92px;
  font-weight: 900;
  line-height: 1;
  letter-spacing: 0.02em;
  background: linear-gradient(135deg, #9c90e6, #e08b7a 70%, #f0b27a);
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
  filter: drop-shadow(0 10px 20px rgba(123, 108, 217, 0.18));
}
.nf h2 {
  font-size: 22px;
  font-weight: 800;
  color: var(--ink);
}
.nf p {
  color: var(--muted);
  margin-bottom: 14px;
}
</style>
