'use client';

import AdminGate from '../admin-gate';
import SentryPanel from './sentry-panel';

export default function ObservabilityPage() {
  return <AdminGate href="/painel/observabilidade"><SentryPanel /></AdminGate>;
}
