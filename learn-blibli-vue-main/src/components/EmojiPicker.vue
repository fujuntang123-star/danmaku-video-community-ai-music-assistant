<template>
  <!-- 表情选择面板 -->
  <div
  v-show="visible"
  class="emoji-picker-popup"
  :style="position"
  @click.stop
>
    <div class="emoji-container">
      <div class="emoji-grid">
        <!-- 循环显示表情 -->
        <button
          v-for="(emoji, index) in emojis"
          :key="index"
          class="emoji-item"
          type="button"
          @click="selectEmoji(emoji)"
        >
          {{ emoji }}
        </button>
      </div>
    </div>
  </div>
</template>

<script setup>
// 接收父组件传入的数据
defineProps({
  // 控制表情面板是否显示
  visible: Boolean,

  // 控制表情面板的位置
  position: {
    type: Object,
    default: () => ({
      top: '40px',
      left: '0'
    })
  }
})

// 向父组件发送选择表情事件
const emit = defineEmits(['select'])

// 原项目使用的表情列表
// 完整的常用表情列表
const emojis = [
  '😀', '😃', '😄', '😁', '😆', '😅', '😂', '🤣', '😊', '😇',
  '🙂', '🙃', '😉', '😌', '😍', '🥰', '😘', '😗', '😙', '😚',
  '😋', '😛', '😝', '😜', '🤪', '🤨', '🧐', '🤓', '😎', '🤩',
  '🥳', '😏', '😒', '😞', '😔', '😟', '😕', '🙁', '☹️', '😣',
  '😖', '😫', '😩', '🥺', '😢', '😭', '😤', '😠', '😡', '🤬',
  '🤗', '🤔', '🤭', '🤫', '🤥', '😶', '😐', '😑', '😬', '🙄',
  '😯', '😦', '😧', '😮', '😲', '🥱', '😴', '🤤', '😪', '😵',
  '🤐', '🥴', '🤢', '🤮', '🤧', '😷', '🤒', '🤕', '🤑', '🤠',
  '👍', '👎', '👌', '✌️', '🤞', '🤟', '🤘', '🤙', '👏', '🙌',
  '👐', '🤲', '🙏', '💪', '👋', '🤝', '💖', '❤️', '🧡', '💛',
  '💚', '💙', '💜', '🖤', '💔', '💕', '💞', '💓', '💗', '💘',
  '🎉', '🎊', '🔥', '✨', '⭐', '🌟', '💯', '✅', '❌', '❗',
  '❓', '💡', '🎁', '🍉', '🍎', '🍔', '🍟', '🍕', '⚽', '🏀'
]
// 选择表情后通知父组件
const selectEmoji = (emoji) => {
  emit('select', emoji)
}
</script>

<style scoped>
/* 表情面板 */
.emoji-picker-popup {
  position: absolute;
  z-index: 2000;
  top: 100%;
  left: 0;
  margin-top: 8px;
  padding: 12px;
  border-radius: 8px;
  background: #fff;
  box-shadow: 0 2px 12px rgba(0, 0, 0, 0.15);
}

/* 表情滚动区域 */
.emoji-container {
  width: 320px;
  height: 240px;
  max-height: 240px;
  overflow-y: auto;
  overflow-x: hidden;
}

/* 自定义滚动条 */
.emoji-container::-webkit-scrollbar {
  width: 6px;
}

.emoji-container::-webkit-scrollbar-thumb {
  border-radius: 3px;
  background: #c9ccd0;
}

.emoji-container::-webkit-scrollbar-track {
  background: #f1f2f3;
}

/* 表情网格：改成 7 列，让每个表情都能完整显示 */
.emoji-grid {
  display: grid;
  grid-template-columns: repeat(7, minmax(0, 1fr));
  gap: 8px;
}

/* 单个表情占满所在网格单元，并限制自身宽度 */
.emoji-item {
  width: 100%;
  min-width: 0;
  box-sizing: border-box;
  padding: 4px 0;
  border: 0;
  border-radius: 4px;
  background: transparent;
  cursor: pointer;
  font-size: 24px;
}

/* 鼠标悬停效果 */
.emoji-item:hover {
  background: #f5f5f5;
  transform: scale(1.2);
}
</style>