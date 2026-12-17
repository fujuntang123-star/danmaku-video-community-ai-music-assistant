<template>
  <div class="app">
    <Header />
    <RouterView />
  </div>
</template>

<script setup>
import { RouterView } from 'vue-router'
import Header from './components/Header.vue' // 导入全站共用的顶部导航
</script>

<style>
.app {
  min-height: 100vh;
  padding-top: 64px;
  background: #f6f7f8;
}

html {
  scroll-behavior: smooth;
}
</style>