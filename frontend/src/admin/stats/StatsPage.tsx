import { OverviewCards } from './OverviewCards'
import { TrendsPanel } from './TrendsPanel'

export function StatsPage() {
  return (
    <>
      <h1 className="page-title">통계</h1>
      <OverviewCards />
      <TrendsPanel />
    </>
  )
}
