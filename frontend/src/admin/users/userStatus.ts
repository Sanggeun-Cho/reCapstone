/** 회원 상태 문구: 정지가 인증 대기보다 앞선다. */
export function userStatusText(user: { status?: 'PENDING' | 'ACTIVE'; suspended?: boolean }): string {
  if (user.suspended) return '정지됨'
  return user.status === 'PENDING' ? '인증 대기' : '정상'
}
