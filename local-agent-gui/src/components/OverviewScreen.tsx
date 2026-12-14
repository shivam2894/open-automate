import React from 'react';
import {
  CheckCircle2,
  AlertCircle,
  Clock,
  Globe,
  Laptop,
  Play,
  Link2,
  ShieldCheck,
  WifiOff,
  ArrowRight,
} from 'lucide-react';
import type { AgentStatusSnapshot } from '../types';

interface OverviewScreenProps {
  status: AgentStatusSnapshot;
  busyAction: string | null;
  onStartAgent: () => void;
  onNavigate: (tab: 'overview' | 'pair' | 'controls' | 'browsers' | 'settings' | 'diagnostics' | 'about') => void;
}

export const OverviewScreen: React.FC<OverviewScreenProps> = ({
  status,
  busyAction,
  onStartAgent,
  onNavigate,
}) => {
  const browserCount = status.installedBrowsers.length;
  const isOnline = status.connectionState === 'ONLINE';
  const needsOnboarding = !status.paired || browserCount === 0 || !status.running;

  const badgeConfig = (() => {
    if (!status.running) {
      return { label: 'Agent Stopped', tone: 'bg-muted text-muted-foreground border-border', icon: WifiOff };
    }
    if (isOnline) {
      return { label: 'Online & Ready', tone: 'bg-emerald-500/15 text-emerald-400 border-emerald-500/30', icon: CheckCircle2 };
    }
    if (status.connectionState === 'AUTH_INVALID') {
      return { label: 'Authorization Invalid', tone: 'bg-rose-500/15 text-rose-400 border-rose-500/30', icon: AlertCircle };
    }
    if (!status.paired) {
      return { label: 'Not Connected Yet', tone: 'bg-amber-500/15 text-amber-400 border-amber-500/30', icon: Link2 };
    }
    return { label: status.connectionState.replace('_', ' '), tone: 'bg-sky-500/15 text-sky-400 border-sky-500/30', icon: Clock };
  })();

  const BadgeIcon = badgeConfig.icon;

  return (
    <div className="space-y-6">
      {/* Primary Status Hero Card */}
      <div className="p-6 rounded-2xl bg-surface border border-border flex flex-col md:flex-row md:items-center justify-between gap-4">
        <div className="space-y-2">
          <div className="flex flex-wrap items-center gap-2.5">
            <span className={`inline-flex items-center gap-1.5 px-3 py-1 rounded-full text-xs font-semibold border ${badgeConfig.tone}`}>
              <BadgeIcon className="w-3.5 h-3.5" />
              {badgeConfig.label}
            </span>
            <span className="text-xs font-mono text-muted-foreground">v{status.agentVersion}</span>
          </div>
          <h2 className="text-xl font-semibold text-foreground tracking-tight">
            {status.agentName || 'This Computer'}
          </h2>
          <p className="text-xs text-muted-foreground">
            {status.personalAgentAvailable
              ? 'Ready to run OpenAutomate tests when you choose "My Local PC" in the web app.'
              : 'Complete the steps below so OpenAutomate can run browser tests on this computer.'}
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {!status.running && (
            <button
              type="button"
              disabled={busyAction !== null || !status.runtimeAvailable}
              onClick={onStartAgent}
              className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl text-xs font-semibold bg-primary text-primary-foreground hover:opacity-90 disabled:opacity-50 transition-all duration-150 active:scale-[0.98]"
            >
              <Play className="w-3.5 h-3.5" />
              {busyAction === 'start' ? 'Starting...' : 'Start Agent'}
            </button>
          )}
          {!status.paired && (
            <button
              type="button"
              onClick={() => onNavigate('pair')}
              className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl text-xs font-semibold bg-surface-raised border border-border text-foreground hover:bg-muted transition-all duration-150 active:scale-[0.98]"
            >
              <Link2 className="w-3.5 h-3.5" />
              Connect Computer
            </button>
          )}
        </div>
      </div>

      {/* First-Run Onboarding Checklist */}
      {needsOnboarding && (
        <div className="p-5 rounded-2xl bg-card border border-border space-y-3">
          <div className="flex items-center justify-between">
            <h3 className="text-sm font-semibold text-foreground">Getting Started Checklist</h3>
            <span className="text-[11px] text-muted-foreground">No terminal commands required</span>
          </div>
          <div className="grid grid-cols-1 md:grid-cols-2 gap-3 text-xs">
            <OnboardingStep
              done={status.runtimeAvailable}
              step="1. Agent Runtime Ready"
              detail={status.runtimeAvailable ? status.runtimeDescription : 'Install or locate the Local Agent runtime.'}
            />
            <OnboardingStep
              done={status.paired}
              step="2. Connect to OpenAutomate"
              detail={status.paired ? `Paired with ${status.serverUrl}` : 'Enter your server URL and one-time pairing token.'}
              actionLabel={!status.paired ? 'Connect Now' : undefined}
              onAction={!status.paired ? () => onNavigate('pair') : undefined}
            />
            <OnboardingStep
              done={browserCount > 0}
              step="3. Install Browsers"
              detail={browserCount > 0 ? `${browserCount} browser engine(s) ready` : 'Install Chromium so tests can run locally.'}
              actionLabel={browserCount === 0 ? 'Manage Browsers' : undefined}
              onAction={browserCount === 0 ? () => onNavigate('browsers') : undefined}
            />
            <OnboardingStep
              done={isOnline}
              step="4. Start & Run on My Local PC"
              detail={isOnline ? 'Online — open OpenAutomate web app and pick My Local PC.' : 'Start the agent so your computer appears Online.'}
              actionLabel={!isOnline ? 'Open Controls' : undefined}
              onAction={!isOnline ? () => onNavigate('controls') : undefined}
            />
          </div>
        </div>
      )}

      {/* Key Metrics Grid */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-4">
        <InfoCard
          icon={Laptop}
          title="Computer & Runtime"
          value={status.paired ? status.agentName : 'Unpaired'}
          sub={`${status.os} · ${status.arch}`}
        />
        <InfoCard
          icon={ShieldCheck}
          title="Control Plane Connection"
          value={status.connectionState}
          sub={status.serverUrl}
        />
        <InfoCard
          icon={Clock}
          title="Last Heartbeat"
          value={status.lastHeartbeatAt ? new Date(status.lastHeartbeatAt).toLocaleTimeString() : 'Not yet recorded'}
          sub={status.lastHeartbeatError || '15s heartbeat interval'}
        />
        <InfoCard
          icon={Globe}
          title="Browser Readiness"
          value={browserCount > 0 ? `${browserCount} / 3 Installed` : 'None Installed'}
          sub={browserCount > 0 ? status.installedBrowsers.join(', ') : 'Install Chromium in Browsers'}
        />
        <InfoCard
          icon={CheckCircle2}
          title="My Local PC Availability"
          value={status.personalAgentAvailable ? 'Available' : 'Unavailable'}
          sub={status.personalAgentAvailable ? `Active jobs: ${status.activeAssignments}/${status.maxConcurrency}` : 'Requires Online status + browser'}
        />
        <InfoCard
          icon={Link2}
          title="Credential Store"
          value={status.credentialStoreType}
          sub={status.credentialPresent ? 'Credentials stored securely' : 'No active credential'}
        />
      </div>
    </div>
  );
};

const InfoCard: React.FC<{
  icon: React.ComponentType<{ className?: string }>;
  title: string;
  value: string;
  sub: string;
}> = ({ icon: Icon, title, value, sub }) => (
  <div className="p-4 rounded-xl bg-surface border border-border space-y-1.5">
    <div className="flex items-center gap-2 text-xs text-muted-foreground">
      <Icon className="w-3.5 h-3.5 text-cyan" />
      <span>{title}</span>
    </div>
    <div className="text-sm font-semibold text-foreground truncate" title={value}>
      {value}
    </div>
    <div className="text-[11px] text-muted-foreground truncate" title={sub}>
      {sub}
    </div>
  </div>
);

const OnboardingStep: React.FC<{
  done: boolean;
  step: string;
  detail: string;
  actionLabel?: string;
  onAction?: () => void;
}> = ({ done, step, detail, actionLabel, onAction }) => (
  <div className="p-3.5 rounded-xl bg-surface border border-border flex items-start justify-between gap-3">
    <div className="space-y-1">
      <div className="flex items-center gap-1.5 font-semibold text-foreground">
        <CheckCircle2 className={`w-3.5 h-3.5 ${done ? 'text-emerald-400' : 'text-muted-foreground/50'}`} />
        <span>{step}</span>
      </div>
      <p className="text-[11px] text-muted-foreground">{detail}</p>
    </div>
    {actionLabel && onAction && (
      <button
        type="button"
        onClick={onAction}
        className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg text-[11px] font-medium bg-primary/15 text-primary hover:bg-primary/25 shrink-0 transition-colors"
      >
        {actionLabel}
        <ArrowRight className="w-3 h-3" />
      </button>
    )}
  </div>
);
