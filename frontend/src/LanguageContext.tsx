import {
  createContext,
  useCallback,
  useContext,
  useState,
  type ReactNode,
} from 'react'
import {
  getStoredLanguage,
  setStoredLanguage,
  translations,
  type Lang,
} from './translations'

type LanguageContextValue = {
  language: Lang
  setLanguage: (lang: Lang) => void
  t: (key: string) => string
}

const LanguageContext = createContext<LanguageContextValue | undefined>(undefined)

function readInitialLanguage(): Lang {
  return getStoredLanguage()
}

export function LanguageProvider({ children }: { children: ReactNode }) {
  const [language, setLanguageState] = useState<Lang>(readInitialLanguage)

  const setLanguage = useCallback((lang: Lang) => {
    setLanguageState(lang)
    setStoredLanguage(lang)
  }, [])

  const t = useCallback(
    (key: string): string => {
      const dict = translations[language]
      return dict[key] ?? translations.EN[key] ?? key
    },
    [language]
  )

  return (
    <LanguageContext.Provider value={{ language, setLanguage, t }}>
      {children}
    </LanguageContext.Provider>
  )
}

export function useLanguage() {
  const ctx = useContext(LanguageContext)
  if (!ctx) {
    throw new Error('useLanguage must be used within a LanguageProvider')
  }
  return ctx
}
