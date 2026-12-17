// mitt 用于在没有直接父子关系的组件之间发送事件
import mitt from 'mitt'

// 整个项目使用同一个实例，发送方与接收方才能互相通信
const eventBus = mitt()

export default eventBus



