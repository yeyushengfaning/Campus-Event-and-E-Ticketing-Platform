<template>
  <el-form label-position="top" class="basic-form">
    <div class="grid-2">
      <el-form-item label="活动标题" required>
        <el-input v-model="model.title" maxlength="150" show-word-limit placeholder="例如：校园歌手大赛决赛" />
      </el-form-item>
      <el-form-item label="活动分类" required>
        <el-select v-model="model.category" filterable allow-create default-first-option placeholder="选择或输入分类" style="width: 100%">
          <el-option v-for="c in categoryOptions" :key="c" :label="c" :value="c" />
        </el-select>
      </el-form-item>
      <el-form-item label="标签（英文逗号分隔）">
        <el-input v-model="model.tags" maxlength="255" placeholder="例如：音乐,演出,决赛" />
      </el-form-item>
      <el-form-item label="活动地点（总地点说明）">
        <el-input v-model="model.location" maxlength="200" placeholder="例如：大学生活动中心主礼堂" />
      </el-form-item>
      <el-form-item label="封面图片地址（选填）">
        <el-input v-model="model.coverUrl" maxlength="255" placeholder="https://... 或 /uploads/...，留空将使用分类主题封面" />
      </el-form-item>
    </div>
    <el-form-item label="活动介绍">
      <el-input v-model="model.description" type="textarea" :autosize="{ minRows: 4, maxRows: 10 }" maxlength="5000" show-word-limit placeholder="向同学们介绍活动内容、亮点与嘉宾" />
    </el-form-item>
    <el-form-item label="参与须知">
      <el-input v-model="model.notice" type="textarea" :autosize="{ minRows: 3, maxRows: 8 }" maxlength="5000" show-word-limit placeholder="例如：请提前 30 分钟凭电子票入场，严禁携带饮料……" />
    </el-form-item>
  </el-form>
</template>

<script setup lang="ts">
const model = defineModel<{
  title: string
  category: string
  tags: string
  location: string
  coverUrl: string
  description: string
  notice: string
}>({ required: true })

const categoryOptions = ['讲座', '演出', '竞赛', '社团', '体育', '展览', '志愿', '培训']
</script>

<style scoped>
.grid-2 {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0 18px;
}

@media (max-width: 760px) {
  .grid-2 {
    grid-template-columns: 1fr;
  }
}
</style>
