import { Seal } from '../components/Seal'
import { Placeholder } from './Placeholder'
import './LoginPage.css'

/** 로그인 화면 자리. 폼은 FE-1이 채운다. */
export function LoginPage() {
  return (
    <main className="login-page">
      <div className="sheet login-page__sheet">
        <Seal size="md" />
        <Placeholder title="로그인" issue="FE-1 (#56)" />
      </div>
    </main>
  )
}
