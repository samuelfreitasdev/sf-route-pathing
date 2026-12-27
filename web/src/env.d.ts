// TypeScript 7 (tsc) does not read .vue files; vue-tsc still resolves their real types.
declare module '*.vue' {
  import type { DefineComponent } from 'vue'
  const component: DefineComponent
  export default component
}
