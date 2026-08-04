import { computed, ref } from 'vue'

type Theme = 'light' | 'dark'

const theme = ref<Theme>('light')
let isThemeInitialized = false

const getPreferredTheme = (): Theme => {
  const saved = window.localStorage.getItem('theme') as Theme | null
  if (saved === 'light' || saved === 'dark') return saved
  return window.matchMedia('(prefers-color-scheme: dark)').matches
    ? 'dark'
    : 'light'
}

const applyTheme = (value: Theme) => {
  document.documentElement.classList.remove('light', 'dark')
  document.documentElement.classList.add(value)
  document.documentElement.setAttribute('data-theme', value)
  window.localStorage.setItem('theme', value)
}

const setTheme = (value: Theme) => {
  theme.value = value
  applyTheme(value)
}

function ensureThemeInitialized() {
  if (isThemeInitialized) return
  isThemeInitialized = true
  setTheme(getPreferredTheme())
}

export function useTheme() {
  ensureThemeInitialized()

  const toggleTheme = () => {
    setTheme(theme.value === 'light' ? 'dark' : 'light')
  }

  return {
    theme,
    toggleTheme,
    isDark: computed(() => theme.value === 'dark'),
  }
}
