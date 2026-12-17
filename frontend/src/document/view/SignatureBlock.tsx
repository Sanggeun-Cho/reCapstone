import type { components } from '../../api/schema'
import { displayName, formatKst } from '../../lib/format'

type Signature = components['schemas']['HandoverSignatureRes']

const STEPS = [
  { step: 'ASSIGNOR', label: '인계자' },
  { step: 'RECEIVER', label: '인수자' },
  { step: 'ADMIN', label: '관리자' },
] as const

/** 서명란: 인계자·인수자·관리자 세 칸. 서명한 칸만 서명자와 시각이 채워진다(정책 5.3). */
export function SignatureBlock({ signatures = [] }: { signatures?: Signature[] }) {
  return (
    <section className="doc-signatures" aria-label="서명란">
      <ul className="doc-signatures__list">
        {STEPS.map(({ step, label }) => {
          const signed = signatures.find((signature) => signature.step === step)
          return (
            <li key={step} className="signature">
              <span className="signature__role">{label}</span>
              <span className="signature__name">{signed ? displayName(signed.signer?.name, signed.signer?.withdrawn) : null}</span>
              <span className="signature__time">{signed?.signedAt ? formatKst(signed.signedAt) : null}</span>
            </li>
          )
        })}
      </ul>
    </section>
  )
}
