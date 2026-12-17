/** 복구 코드 목록. 서버가 한 번만 알려 주므로 화면에서 바로 저장하도록 안내한다. */
export function RecoveryCodes({ codes }: { codes: string[] }) {
  return (
    <div className="form">
      <p>
        복구 코드는 지금 한 번만 보여 드려요. 인증 앱을 쓸 수 없을 때 코드 대신 쓸 수 있으니 안전한 곳에 저장해 두세요.
      </p>
      <ul className="recovery-codes" aria-label="복구 코드">
        {codes.map((code) => (
          <li key={code}>
            <code>{code}</code>
          </li>
        ))}
      </ul>
    </div>
  )
}
