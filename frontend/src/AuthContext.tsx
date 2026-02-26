import {
  createContext,
  useCallback,
  useContext,
  useState,
  type ReactNode,
} from 'react'
import { login as apiLogin, type LoginRequest, type UserSummary } from './api'

interface AuthContextValue {
  user: UserSummary | null
  token: string | null
  login: (credentials: LoginRequest) => Promise<void>
  logout: () => void
}

const AuthContext = createContext<AuthContextValue | undefined>(undefined)

function readStoredAuth(): { token: string | null; user: UserSummary | null } {
  const savedToken = localStorage.getItem('authToken')
  const savedUser = localStorage.getItem('authUser')
  if (!savedToken || !savedUser) return { token: null, user: null }
  try {
    return { token: savedToken, user: JSON.parse(savedUser) as UserSummary }
  } catch {
    localStorage.removeItem('authToken')
    localStorage.removeItem('authUser')
    return { token: null, user: null }
  }
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [auth, setAuth] = useState(readStoredAuth)
  const user = auth.user
  const token = auth.token

  const login = useCallback(async (credentials: LoginRequest) => {
    const response = await apiLogin(credentials)
    localStorage.setItem('authToken', response.token)
    localStorage.setItem('authUser', JSON.stringify(response.user))
    setAuth({ token: response.token, user: response.user })
  }, [])

  const logout = useCallback(() => {
    setAuth({ token: null, user: null })
    localStorage.removeItem('authToken')
    localStorage.removeItem('authUser')
  }, [])

  return (
    <AuthContext.Provider value={{ user, token, login, logout }}>{children}</AuthContext.Provider>
  )
}

export function useAuth() {
  const ctx = useContext(AuthContext)
  if (!ctx) {
    throw new Error('useAuth must be used within an AuthProvider')
  }
  return ctx
}

